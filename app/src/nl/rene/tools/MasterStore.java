package nl.rene.tools;

import nl.rene.kern.Taal;

import android.content.ContentValues;
import android.content.Context;
import android.database.Cursor;
import android.database.sqlite.SQLiteDatabase;
import org.json.JSONArray;
import org.json.JSONObject;
import javax.crypto.SecretKey;
import java.io.File;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Versleutelde centrale repository. Gegevensactie, auditregel en geauthenticeerd controlepunt vormen één transactie. */
final class MasterStore {
    private MasterStore(){ }
    static final Object LOCK=new Object();
    static final String DIRECTORY="masterdata";
    static File file(Context c){return new File(new File(c.getFilesDir(),DIRECTORY),"master.db");}
    static boolean exists(Context c){return file(c).isFile();}
    static final class PreserveCorruption implements android.database.DatabaseErrorHandler {
        @Override public void onCorruption(SQLiteDatabase db){throw new android.database.sqlite.SQLiteDatabaseCorruptException();}
    }
    interface Commit { void run()throws Exception; }
    interface Work { JSONObject run(SQLiteDatabase db,SecretKey key,JSONObject head)throws Exception; }

    static JSONObject transaction(Context c,SecretKey key,MasterSession session,String token,Work work)throws Exception{
        return transaction(c,key,session,token,work,()->{});
    }
    /** Welke actie de lopende transactie in het logboek zette (voor de meting van trage acties; alleen vaste woorden). */
    private static final ThreadLocal<String> ACTIE=new ThreadLocal<>();
    /** Duurt een actie langer dan dit, dan een regel in het foutlogboek met waar de tijd zat (alleen aantallen). */
    static final long TRAAG_MS=1500;

    static JSONObject transaction(Context c,SecretKey key,MasterSession session,String token,Work work,Commit commit)throws Exception{
        long[] tijd=new long[4];String meting=null;
        try{return transactie(c,key,session,token,work,commit,tijd);}
        finally{
            long totaal=tijd[0]==0?0:android.os.SystemClock.elapsedRealtime()-tijd[0];
            if(totaal>TRAAG_MS)meting=meting(c,ACTIE.get(),totaal,tijd);
            ACTIE.remove();
            if(meting!=null)App.log(c,"STAMGEGEVENS",meting);
        }
    }
    /** "traag: list 3200 ms (controle 900+880, werk 1300), gegevens 23 (8.1 MB), logboekregels 5400": waar de tijd zat. */
    private static String meting(Context c,String actie,long totaal,long[] t){
        long n=0,bytes=0,ev=0;
        try{SQLiteDatabase db=SQLiteDatabase.openDatabase(file(c).getPath(),null,SQLiteDatabase.OPEN_READONLY);
            try{n=number(db,"SELECT COUNT(*) FROM records");bytes=number(db,"SELECT CAST(TOTAL(LENGTH(body)) AS INTEGER) FROM records");ev=number(db,"SELECT COUNT(*) FROM events");}finally{db.close();}
        }catch(Throwable ignored){}
        return "traag: "+(actie==null?"?":actie)+" "+totaal+" ms (controle "+(t[2]==0?"?":t[1]+"+"+t[3])+", werk "+(t[2]==0?"?":String.valueOf(t[2]))+"), gegevens "+n
            +" ("+String.format(java.util.Locale.ROOT,"%.1f",bytes/1048576.0)+" MB), logboekregels "+ev;
    }
    private static JSONObject transactie(Context c,SecretKey key,MasterSession session,String token,Work work,Commit commit,long[] tijd)throws Exception{
        synchronized(LOCK){
            tijd[0]=android.os.SystemClock.elapsedRealtime();
            session.require(token);File f=file(c);File parent=f.getParentFile();if(!parent.isDirectory()&&!parent.mkdirs())throw new MasterError(Taal.T("Stamgegevens opslaan lukt niet"));
            SQLiteDatabase db=SQLiteDatabase.openDatabase(f.getPath(),null,SQLiteDatabase.CREATE_IF_NECESSARY,new PreserveCorruption());
            try{
                try(Cursor setting=db.rawQuery("PRAGMA secure_delete=ON",null)){if(!setting.moveToFirst()||setting.getInt(0)!=1)throw new MasterError(Taal.T("Stamgegevens opslaan lukt niet"));}
                db.beginTransaction();
                db.execSQL("CREATE TABLE IF NOT EXISTS records(id TEXT PRIMARY KEY,rev INTEGER NOT NULL,body BLOB NOT NULL)");
                db.execSQL("CREATE TABLE IF NOT EXISTS events(seq INTEGER PRIMARY KEY,body BLOB NOT NULL)");
                db.execSQL("CREATE TABLE IF NOT EXISTS control(id INTEGER PRIMARY KEY CHECK(id=1),body BLOB NOT NULL)");
                fotosOudTabel(db,key);
                long a=android.os.SystemClock.elapsedRealtime();
                JSONObject head=verify(db,key);long b=android.os.SystemClock.elapsedRealtime();
                JSONObject result=work.run(db,key,head);long d=android.os.SystemClock.elapsedRealtime();
                verify(db,key);tijd[1]=b-a;tijd[2]=d-b;tijd[3]=android.os.SystemClock.elapsedRealtime()-d;
                synchronized(session){session.touch(token);commit.run();db.setTransactionSuccessful();db.endTransaction();}
                return result;
            }finally{try{if(db.inTransaction())db.endTransaction();}finally{db.close();}}
        }
    }
    /**
     * De tabel met eerdere kaartfoto's kwam er later bij. De controle vergelijkt het hele schema: bestaande stamgegevens
     * worden daarom eerst met het oude schema gecontroleerd, daarna komt de tabel erbij en het nieuwe schema in de controleregel.
     */
    static void fotosOudTabel(SQLiteDatabase db,SecretKey key)throws Exception{
        if(number(db,"SELECT COUNT(*) FROM sqlite_master WHERE type='table' AND name='fotos_oud'")!=0)return;
        boolean bestaand=number(db,"SELECT COUNT(*) FROM control WHERE id=1")!=0;
        JSONObject head=bestaand?verify(db,key):null;
        db.execSQL("CREATE TABLE fotos_oud(n INTEGER PRIMARY KEY AUTOINCREMENT,id TEXT NOT NULL,side TEXT NOT NULL,t INTEGER NOT NULL,k TEXT NOT NULL,body BLOB NOT NULL)");
        if(head==null)return;
        head.put("schema",schemaDigest(db));
        ContentValues control=new ContentValues();control.put("id",1);control.put("body",MasterCipher.encrypt(key,"control",bytes(head)));db.insertWithOnConflict("control",null,control,SQLiteDatabase.CONFLICT_REPLACE);
    }
    static JSONObject decode(byte[] bytes)throws Exception{return new JSONObject(new String(bytes,StandardCharsets.UTF_8));}
    static byte[] bytes(JSONObject o){return o.toString().getBytes(StandardCharsets.UTF_8);}
    static long number(SQLiteDatabase db,String sql){try(Cursor c=db.rawQuery(sql,null)){return c.moveToFirst()?c.getLong(0):0;}}
    static byte[] eventBlob(SQLiteDatabase db,long seq){try(Cursor c=db.rawQuery("SELECT body FROM events WHERE seq=?",new String[]{Long.toString(seq)})){return c.moveToFirst()?c.getBlob(0):null;}}
    static String digest(SQLiteDatabase db)throws Exception{
        java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");
        try(Cursor c=db.rawQuery("SELECT id,rev,body FROM records ORDER BY id",null)){
            while(c.moveToNext()){
                hash.update((c.getString(0)+"/"+c.getLong(1)+"/").getBytes(StandardCharsets.UTF_8));hash.update(java.security.MessageDigest.getInstance("SHA-256").digest(c.getBlob(2)));
            }
        }
        return MasterCipher.hash(hash.digest());
    }
    static String eventsDigest(SQLiteDatabase db)throws Exception{
        java.security.MessageDigest hash=java.security.MessageDigest.getInstance("SHA-256");
        try(Cursor c=db.rawQuery("SELECT seq,body FROM events ORDER BY seq",null)){while(c.moveToNext()){hash.update((c.getLong(0)+"/").getBytes(StandardCharsets.UTF_8));hash.update(java.security.MessageDigest.getInstance("SHA-256").digest(c.getBlob(1)));}}
        return MasterCipher.hash(hash.digest());
    }
    static String schemaDigest(SQLiteDatabase db)throws Exception{
        StringBuilder schema=new StringBuilder();
        try(Cursor c=db.rawQuery("SELECT type,name,sql FROM sqlite_master ORDER BY type,name",null)){while(c.moveToNext())schema.append(c.getString(0)).append('/').append(c.getString(1)).append('/').append(c.getString(2)).append('\n');}
        return MasterCipher.hash(schema.toString().getBytes(StandardCharsets.UTF_8));
    }
    static JSONObject verify(SQLiteDatabase db,SecretKey key)throws Exception{
        JSONObject head=null;
        try(Cursor c=db.rawQuery("SELECT body FROM control WHERE id=1",null)){if(c.moveToFirst())head=decode(MasterCipher.decrypt(key,"control",c.getBlob(0)));}
        long seq=number(db,"SELECT COALESCE(MAX(seq),0) FROM events"),count=number(db,"SELECT COUNT(*) FROM events");
        String state=digest(db);
        if(head==null){
            if(MasterKeys.has(MasterKeys.READY)||seq!=0||number(db,"SELECT COUNT(*) FROM records")!=0)throw integrity();
            head=new JSONObject().put("seq",0).put("hash","").put("state",state).put("events",eventsDigest(db)).put("schema",schemaDigest(db));
        }
        if(!head.getString("schema").equals(schemaDigest(db))||!head.getString("events").equals(eventsDigest(db))||head.getLong("seq")!=seq||count!=seq||!head.getString("state").equals(state)||seq>0&&!head.getString("hash").equals(MasterCipher.hash(eventBlob(db,seq))))throw integrity();
        return head;
    }
    static Exception integrity(){return new MasterError(Taal.T("Stamgegevens of logboek zijn beschadigd; er worden geen gegevens vervangen"));}
    static void append(SQLiteDatabase db,SecretKey key,JSONObject head,String action,String source,String role,JSONObject record,JSONArray fields)throws Exception{
        MasterSchema.source(source);long seq=head.getLong("seq")+1;ACTIE.set(action);
        JSONObject event=new JSONObject().put("seq",seq).put("t",System.currentTimeMillis()).put("action",action).put("source",source).put("role",role)
                .put("id",record==null?"":record.getString("id")).put("label",record==null?"":record.getString("label"))
                .put("revision",record==null?0:record.getLong("revision")).put("fields",fields==null?new JSONArray():fields).put("prev",head.getString("hash"));
        byte[] sealed=MasterCipher.encrypt(key,"event/"+seq,bytes(event));ContentValues values=new ContentValues();values.put("seq",seq);values.put("body",sealed);db.insertOrThrow("events",null,values);
        head.put("seq",seq).put("hash",MasterCipher.hash(sealed)).put("state",digest(db)).put("events",eventsDigest(db));
        ContentValues control=new ContentValues();control.put("id",1);control.put("body",MasterCipher.encrypt(key,"control",bytes(head)));db.insertWithOnConflict("control",null,control,SQLiteDatabase.CONFLICT_REPLACE);
    }
    static JSONObject record(SQLiteDatabase db,SecretKey key,String id)throws Exception{
        if(id==null||!id.matches("[a-f0-9-]{36}"))throw new MasterError(Taal.T("Ongeldige gegevensverwijzing"));
        try(Cursor c=db.rawQuery("SELECT rev,body FROM records WHERE id=?",new String[]{id})){
            if(!c.moveToFirst())throw new MasterError(Taal.T("Deze stamgegevens bestaan niet meer"));
            JSONObject o=decode(MasterCipher.decrypt(key,"record/"+id+"/"+c.getLong(0),c.getBlob(1)));
            if(!id.equals(o.getString("id"))||c.getLong(0)!=o.getLong("revision"))throw integrity();return o;
        }
    }
    static JSONArray names(JSONObject fields){JSONArray a=new JSONArray();java.util.Iterator<String> it=fields.keys();while(it.hasNext())a.put(it.next());return a;}
    static JSONObject summary(JSONObject r)throws Exception{return new JSONObject().put("id",r.getString("id")).put("label",r.getString("label")).put("type",r.getString("type")).put("revision",r.getLong("revision")).put("person",r.getJSONObject("fields").optString("persoon"));}
    static JSONObject listed(JSONObject r,String source)throws Exception{return listed(r,source,null);}
    /**
     * Alleen in het overzicht van Stamgegevens zelf: bij een relatie wie met wie, welke relatie en de status (de toelichting pas
     * bij openen); bij een document soort, geldig tot en het aantal foto's (nooit het nummer); bij een persoon of hij bekend is
     * bij de assistent, of hij aan een contact gekoppeld is en of er een notitie bij staat (niet welke); bij vaste formuliergegevens welke stamgegevens erin gekozen zijn.
     */
    static JSONObject listed(JSONObject r,String source,Set<String> known)throws Exception{
        JSONObject out=summary(r),f=r.getJSONObject("fields");String type=r.getString("type");
        if(!"masterdata".equals(source))return out;
        if("relatie".equals(type))out.put("van",f.optString("vanPersoon")).put("naar",f.optString("naarPersoon")).put("relatie",f.optString("relatie")).put("status",f.optString("status"));
        if("identiteit".equals(type)){JSONObject images=r.optJSONObject("images");out.put("soort",f.optString("documentsoort")).put("geldig",f.optString("geldig")).put("fotos",images==null?0:images.length());}
        if("persoon".equals(type))out.put("bekend",known!=null&&known.contains(r.getString("id"))).put("delen",f.optString("delen")).put("contact",!f.optString("contact").isEmpty()).put("roepnaam",f.optString("roepnaam")).put("tekst",!f.optString("context").isEmpty()).put("woonadres",f.optString("woonadres"));
        if("reis".equals(type))out.put("van",f.optString("van")).put("tot",f.optString("tot"));
        if("formulier".equals(type)){
            JSONObject refs=new JSONObject();for(String k:MasterFormProfile.FIELDS)if(MasterFormProfile.reference(k)!=null&&!f.optString(k).isEmpty())refs.put(k,f.getString(k));
            out.put("formulier",f.optString("formulier")).put("alleen",f.optString("alleen")).put("refs",refs);
        }
        if("profiel".equals(type)){for(String k:MasterSchema.PROFILE)if(!"persoon".equals(k)&&!"context".equals(k))out.put(k,f.optString(k));out.put("tekst",!f.optString("context").isEmpty());}
        return out;
    }
    static JSONArray records(SQLiteDatabase db,SecretKey key)throws Exception{JSONArray out=new JSONArray();try(Cursor c=db.rawQuery("SELECT id FROM records ORDER BY id",null)){while(c.moveToNext()){JSONObject r=record(db,key,c.getString(0));r.remove("images");out.put(r);}}return out;}
    static void person(SQLiteDatabase db,SecretKey key,String id)throws Exception{if(!id.isEmpty()&&!"persoon".equals(record(db,key,id).getString("type")))throw new MasterError(Taal.T("Kies een gekoppelde persoon"));}
    static JSONObject refreshContext(Context c,SecretKey key,MasterSession session,String token)throws Exception{
        JSONObject[] app={new JSONObject()};String[] postcode={null};transaction(c,key,session,token,(db,k,h)->{
            JSONArray all=records(db,k);app[0]=MasterIdentity.app(all);
            try{postcode[0]=MasterIdentity.eigenPostcode(all);}catch(Throwable ignored){ } // een fout hier mag Stamgegevens niet raken
            append(db,k,h,"app_context","masterdata","",null,null);return new JSONObject();
        },()->MasterAppContext.publish(c,app[0]));
        // Pakketten: je eigen postcode voor PostNL en GLS (alleen als dat daar aan staat; nooit in de Play-versie)
        if(postcode[0]!=null&&PlayPolicy.allows(c,"pakketten"))try{if(Pakketten.uitStamgegevens(c,postcode[0]))PakkettenJob.schedule(c);}catch(Throwable later){App.log(c,"PAKKET","postcode uit stamgegevens lukt niet: "+later.getClass().getSimpleName());}
        return app[0];
    }

    /**
     * Tekst over jezelf staat voortaan op één plek: Over mij bij de assistent. Wat nog in je eigen persoon of het app-profiel
     * staat, gaat daarheen (bij ontgrendelen vanzelf als het al gedeeld werd en past, anders als Rene erom vraagt) of weg.
     * Past het niet (meer dan LocalAi.TEXT_MAX tekens samen), dan blijft het staan.
     */
    static JSONObject aboutMove(Context c,SecretKey key,MasterSession session,String token,String mode)throws Exception{
        if(!"vanzelf".equals(mode)&&!"verplaats".equals(mode)&&!"wis".equals(mode))throw new MasterError(Taal.T("Ongeldige stamgegevens"));
        final String[] about={null};
        JSONObject result=transaction(c,key,session,token,(db,k,h)->{
            JSONArray all=records(db,k);JSONObject profile=null;
            for(int i=0;i<all.length();i++)if("profiel".equals(all.getJSONObject(i).getString("type")))profile=record(db,k,all.getJSONObject(i).getString("id"));
            if(profile==null)return new JSONObject().put("moved",false);
            JSONObject me=null;String self=profile.getJSONObject("fields").optString("persoon");
            if(!self.isEmpty())try{me=record(db,k,self);}catch(MasterError gone){me=null;}
            java.util.List<JSONObject> holders=new ArrayList<>();java.util.LinkedHashSet<String> texts=new java.util.LinkedHashSet<>();
            for(JSONObject r:new JSONObject[]{me,profile}){if(r==null)continue;String t=r.getJSONObject("fields").optString("context").trim();if(!t.isEmpty()){holders.add(r);texts.add(t);}}
            if(holders.isEmpty())return new JSONObject().put("moved",false);
            if("vanzelf".equals(mode)&&!"ja".equals(profile.getJSONObject("fields").optString("delen")))return new JSONObject().put("moved",false).put("wacht",true);
            if(!"wis".equals(mode)){
                String now=LocalAi.cfg(c,"about").trim();StringBuilder joined=new StringBuilder(now);
                for(String t:texts)if(!now.contains(t)){if(joined.length()>0)joined.append('\n');joined.append(t);}
                if(joined.length()>LocalAi.TEXT_MAX)return new JSONObject().put("moved",false).put("wacht",true).put("teLang",true);
                about[0]=joined.toString();
            }
            for(JSONObject r:holders){r.getJSONObject("fields").remove("context");rewrite(c,db,k,h,r,"wis".equals(mode)?"about_clear":"about_move",new JSONArray().put("context"));}
            return new JSONObject().put("moved",true);
        },()->{if(about[0]!=null&&!LocalAi.cfgSet(c,"about",about[0]).isEmpty())throw new MasterError(Taal.T("Over mij bijwerken lukt niet"));});
        return result;
    }
    private static void rewrite(Context c,SQLiteDatabase db,SecretKey k,JSONObject h,JSONObject r,String action,JSONArray fields)throws Exception{
        String id=r.getString("id");long rev=r.getLong("revision")+1;r.put("revision",rev).put("updated",System.currentTimeMillis());
        ContentValues values=new ContentValues();values.put("rev",rev);values.put("body",MasterCipher.encrypt(k,"record/"+id+"/"+rev,bytes(r)));
        MasterAppContext.invalidate(c);db.update("records",values,"id=?",new String[]{id});append(db,k,h,action,"masterdata","",r,fields);
    }

    static JSONObject unlock(Context c,SecretKey key,MasterSession session,String token)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{append(db,k,h,"unlock","masterdata","",null,null);return new JSONObject().put("ok",true);});
    }
    static JSONObject list(Context c,SecretKey key,MasterSession session,String token,String source,String role)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{
            MasterSchema.context(source,role);JSONArray result=new JSONArray(),all=new JSONArray();
            try(Cursor cursor=db.rawQuery("SELECT id FROM records ORDER BY id",null)){
                while(cursor.moveToNext()){
                    JSONObject r=record(db,k,cursor.getString(0));
                    if(!"masterdata".equals(source))try{if(MasterSchema.permitted(source,role,r.getString("type")).isEmpty())continue;}catch(Exception denied){continue;}
                    JSONObject images=r.optJSONObject("images");
                    if(images!=null){JSONObject sides=new JSONObject();for(java.util.Iterator<String> it=images.keys();it.hasNext();)sides.put(it.next(),true);r.put("images",sides);}
                    all.put(r);
                }
            }
            Set<String> known="masterdata".equals(source)?MasterIdentity.known(all):null;
            for(int i=0;i<all.length();i++)result.put(listed(all.getJSONObject(i),source,known));
            append(db,k,h,"list",source,role,null,null);return new JSONObject().put("records",result);
        });
    }
    static JSONObject read(Context c,SecretKey key,MasterSession session,String token,String id,String source,String role)throws Exception{
        JSONObject result=transaction(c,key,session,token,(db,k,h)->{
            MasterSchema.context(source,role);JSONObject r=record(db,k,id),f="masterdata".equals(source)?r.getJSONObject("fields"):MasterSchema.projection(MasterContacts.withLive(c,r),source,role);
            append(db,k,h,"view",source,role,r,names(f));JSONObject out=summary(r);out.put("fields",f);if("masterdata".equals(source)&&r.has("images")){JSONObject images=r.getJSONObject("images");out.put("images",new JSONObject().put("front",images.has("front")).put("back",images.has("back")));}return new JSONObject().put("record",out);
        });
        // Op het visitekaartje: telefoon en e-mail zoals ze nu in Contacten staan (de bewaarde waarden blijven de terugval).
        JSONObject out=result.getJSONObject("record");String contact=out.getJSONObject("fields").optString("contact");
        if("masterdata".equals(source)&&"persoon".equals(out.getString("type"))&&!contact.isEmpty())out.put("live",MasterContacts.live(c,contact));
        return result;
    }
    /** Bellen, een bericht of Contacten openen vanaf het visitekaartje: alleen de opzoeksleutel en het bewaarde nummer, met een regel in het logboek. */
    static JSONObject contactUse(Context c,SecretKey key,MasterSession session,String token,String id,String what)throws Exception{
        if(!MasterContacts.ACTIONS.contains(what))throw new MasterError(Taal.T("Ongeldige stamgegevens"));
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(!"persoon".equals(r.getString("type")))throw new MasterError(Taal.T("Kies een gekoppelde persoon"));
            JSONObject f=r.getJSONObject("fields");append(db,k,h,"contact_use","masterdata","",r,new JSONArray().put("contact".equals(what)?"contact":"telefoon"));
            return new JSONObject().put("contact",f.optString("contact")).put("telefoon",f.optString("telefoon"));
        });
    }
    static JSONObject save(Context c,SecretKey key,MasterSession session,String token,JSONObject input)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->saveRecord(c,db,k,h,input));
    }
    private static JSONObject saveRecord(Context c,SQLiteDatabase db,SecretKey k,JSONObject h,JSONObject input)throws Exception{
        JSONObject clean=MasterSchema.clean(input);
        boolean fresh=input.optString("id").isEmpty();JSONObject old=fresh?null:record(db,k,input.getString("id"));
        if(old!=null&&(old.getLong("revision")!=input.getLong("revision")||!old.getString("type").equals(clean.getString("type"))))throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
        if(fresh&&number(db,"SELECT COUNT(*) FROM records")>=2000)throw new MasterError(Taal.T("Maximaal 2000 stamgegevens"));
        JSONObject fields=clean.getJSONObject("fields");
        if("persoon".equals(clean.getString("type")))woonadres(c,db,k,h,fields,null);
        person(db,k,fields.optString("persoon"));person(db,k,fields.optString("vanPersoon"));person(db,k,fields.optString("naarPersoon"));
        if("formulier".equals(clean.getString("type")))MasterFormProfile.validate(fields,ref->record(db,k,ref),MasterFormProfile.self(records(db,k)));
        if(clean.getString("type").equals("profiel")&&fresh){JSONArray all=records(db,k);for(int i=0;i<all.length();i++)if(all.getJSONObject(i).getString("type").equals("profiel"))throw new MasterError(Taal.T("Er mag maar één eigen app-profiel zijn"));}
        String id=fresh?java.util.UUID.randomUUID().toString():old.getString("id");long rev=fresh?1:old.getLong("revision")+1;
        JSONObject r=new JSONObject(clean.toString()).put("id",id).put("revision",rev).put("created",fresh?System.currentTimeMillis():old.getLong("created")).put("updated",System.currentTimeMillis());
        if(old!=null&&old.has("images"))r.put("images",old.getJSONObject("images"));
        ContentValues values=new ContentValues();values.put("id",id);values.put("rev",rev);values.put("body",MasterCipher.encrypt(k,"record/"+id+"/"+rev,bytes(r)));
        MasterAppContext.invalidate(c);
        if(fresh)db.insertOrThrow("records",null,values);else db.update("records",values,"id=?",new String[]{id});
        JSONArray changed=new JSONArray();for(String field:MasterSchema.fields(r.getString("type")))if(old==null||!old.getJSONObject("fields").optString(field).equals(r.getJSONObject("fields").optString(field)))changed.put(field);
        if(old==null||!old.getString("label").equals(r.getString("label")))changed.put("label");
        append(db,k,h,fresh?"create":"update","masterdata","",r,changed);
        if(!fresh&&"adres".equals(r.getString("type")))bewonersBij(c,db,k,h,r);
        return new JSONObject().put("record",summary(r));
    }

    /**
     * Een persoon woont op een adres uit Adressen (MasterAdressen). Gekozen adres: straat, postcode, plaats en land komen
     * daarvan. Geen adres gekozen maar wel iets ingevuld (uit Contacten, een oudere versie): dan hetzelfde adres uit
     * Adressen, of een nieuw adres daar. Zo staat elk adres één keer in Adressen. Geeft de velden die bij de persoon veranderden.
     * sleutels: adres-sleutel → id (null = nu opzoeken; bij het koppelen van iedereen tegelijk één keer gemaakt).
     */
    private static java.util.List<String> woonadres(Context c,SQLiteDatabase db,SecretKey k,JSONObject h,JSONObject fields,java.util.Map<String,String> sleutels)throws Exception{
        String id=fields.optString("woonadres");
        if(!id.isEmpty()){
            JSONObject a=record(db,k,id);
            if(!"adres".equals(a.getString("type")))throw new MasterError(Taal.T("Kies het adres opnieuw"));
            return MasterAdressen.veranderd(a.getJSONObject("fields"),fields);
        }
        if(!MasterAdressen.heeftAdres(fields))return new java.util.ArrayList<>();
        String sleutel=MasterAdressen.sleutel(fields);
        if(sleutels==null)sleutels=adresSleutels(db,k);
        String bestaand=sleutel.isEmpty()?null:sleutels.get(sleutel);
        java.util.List<String> anders;
        if(bestaand!=null){anders=MasterAdressen.veranderd(record(db,k,bestaand).getJSONObject("fields"),fields);fields.put("woonadres",bestaand);}
        else{
            JSONObject nieuw=MasterAdressen.nieuwAdres(fields);
            JSONObject uit=saveRecord(c,db,k,h,new JSONObject().put("type","adres").put("label",MasterAdressen.label(nieuw)).put("fields",nieuw));
            fields.put("woonadres",uit.getJSONObject("record").getString("id"));anders=new java.util.ArrayList<>();
            if(!sleutel.isEmpty())sleutels.put(sleutel,fields.getString("woonadres"));
        }
        anders.add("woonadres");return anders;
    }
    private static java.util.Map<String,String> adresSleutels(SQLiteDatabase db,SecretKey k)throws Exception{
        java.util.Map<String,String> m=new java.util.HashMap<>();JSONArray alle=records(db,k);
        for(int i=0;i<alle.length();i++){JSONObject r=alle.getJSONObject(i);if(!"adres".equals(r.getString("type")))continue;
            String s=MasterAdressen.sleutel(r.getJSONObject("fields"));if(!s.isEmpty()&&!m.containsKey(s))m.put(s,r.getString("id"));}
        return m;
    }

    /** Een adres is aangepast: wie er woont krijgt de nieuwe straat, postcode, plaats en land (in dezelfde transactie). */
    private static void bewonersBij(Context c,SQLiteDatabase db,SecretKey k,JSONObject h,JSONObject adres)throws Exception{
        String id=adres.getString("id");
        JSONArray alle=records(db,k);
        for(int i=0;i<alle.length();i++){JSONObject p=alle.getJSONObject(i);
            if(!"persoon".equals(p.getString("type"))||!id.equals(p.getJSONObject("fields").optString("woonadres")))continue;
            JSONObject vol=record(db,k,p.getString("id"));
            java.util.List<String> anders=MasterAdressen.veranderd(adres.getJSONObject("fields"),vol.getJSONObject("fields"));
            if(!anders.isEmpty())rewrite(c,db,k,h,vol,"update",new JSONArray(anders));
        }
    }

    /**
     * Eén keer (vlag in het controlepunt), na het ontgrendelen in een eigen transactie (zoals Over mij): wie nog een eigen
     * adres had, woont daarna op een adres uit Adressen; gelijke adressen worden één adres. Lukt het bij één persoon niet
     * (bijv. het maximum aantal stamgegevens), dan blijft die persoon zoals hij was. Een andere fout zet alles terug en het
     * volgende ontgrendelen probeert het opnieuw; ontgrendelen zelf hangt er nooit van af (MasterBridge vangt alles).
     */
    /** Al gekoppeld (gezien in deze uitvoering van de app): dan niet bij elk ontgrendelen een extra transactie. */
    private static volatile boolean adressenKlaar,adresAlleenKlaar;
    /**
     * Eén keer (vlag adresAlleen): een adres heeft geen naam en telefoon meer (MasterSchema.ADDRESS). De naam staat al als naam in
     * het overzicht (label) en blijft daar; een telefoon gaat naar wie er woont en nog geen telefoon heeft. Na het ontgrendelen in
     * een eigen transactie, net als adressenKoppelen; ontgrendelen hangt er nooit van af.
     */
    static JSONObject adresAlleen(Context c,SecretKey key,MasterSession session,String token)throws Exception{
        if(adresAlleenKlaar)return new JSONObject().put("aangepast",0);
        JSONObject uit=transaction(c,key,session,token,(db,k,h)->{
            if(h.optBoolean("adresAlleen"))return new JSONObject().put("aangepast",0);
            h.put("adresAlleen",true); // vooraf: elke append hieronder bewaart het controlepunt mét de vlag
            JSONArray alle=records(db,k);int n=0,naarBewoner=0,naarOrganisatie=0,inNaam=0;java.util.Set<String> kregen=new java.util.HashSet<>();
            for(int i=0;i<alle.length();i++){JSONObject a=alle.getJSONObject(i);
                if(!"adres".equals(a.getString("type")))continue;JSONObject af=a.getJSONObject("fields");
                if(!af.has("naam")&&!af.has("telefoon"))continue;
                String id=a.getString("id"),tel=af.optString("telefoon").trim();
                java.util.List<JSONObject> bewoners=new java.util.ArrayList<>();
                for(int j=0;j<alle.length();j++){JSONObject p=alle.getJSONObject(j);if("persoon".equals(p.getString("type"))&&id.equals(p.getJSONObject("fields").optString("woonadres")))bewoners.add(p);}
                JSONObject vol=record(db,k,id);JSONObject vf=vol.getJSONObject("fields");
                if(!tel.isEmpty()&&bewoners.isEmpty()){
                    // Niemand woont er: een bestemming (camping, hotel, familie). Dan een organisatie met naam, adres en telefoon,
                    // zodat er niets verloren gaat (en de reistoestemming de accommodatie en telefoon nog vindt).
                    String naam=vf.optString("naam").trim();if(naam.isEmpty())naam=vol.getString("label");
                    vf.put("naam",naam.length()>240?naam.substring(0,240):naam);vol.put("type","organisatie");
                    rewrite(c,db,k,h,vol,"address_only",new JSONArray().put("naam"));naarOrganisatie++;n++;continue;
                }
                boolean bewaard=tel.isEmpty(),weg0=false;
                for(JSONObject p:bewoners){JSONObject pf=p.getJSONObject("fields");
                    if(tel.equals(pf.optString("telefoon").trim()))bewaard=true;
                    // Wie aan een contact gekoppeld is, krijgt telefoon en e-mail al vers uit Contacten
                    if(tel.isEmpty()||!pf.optString("telefoon").isEmpty()||!pf.optString("contact").isEmpty()||!kregen.add(p.getString("id")))continue;
                    JSONObject pv=record(db,k,p.getString("id"));pv.getJSONObject("fields").put("telefoon",tel);
                    rewrite(c,db,k,h,pv,"address_only",new JSONArray().put("telefoon"));bewaard=true;naarBewoner++;
                }
                if(!bewaard){
                    // Iedereen die er woont heeft al een ander nummer: het nummer in de naam in het overzicht, zodat het niet weg is
                    // (een lange naam wordt ingekort; het nummer blijft altijd helemaal staan, telefoon is hooguit 240 tekens)
                    String naam=vol.getString("label"),t=tel.length()>100?tel.substring(0,100):tel;
                    int ruimte=120-3-t.length();
                    vol.put("label",(naam.length()>ruimte?naam.substring(0,ruimte).trim():naam)+" · "+t);inNaam++;weg0=true;
                    if(t.length()<tel.length())App.log(c,"STAMGEGEVENS","adressen: telefoon ingekort tot 100 tekens"); // geen echt nummer
                }
                JSONArray weg=new JSONArray();
                for(String veld:new String[]{"naam","telefoon"})if(vf.has(veld)){vf.remove(veld);weg.put(veld);}
                if(weg0)weg.put("label");
                rewrite(c,db,k,h,vol,"address_only",weg);n++;
            }
            if(n==0)append(db,k,h,"address_only","masterdata","",null,null); // ook zonder aanpassing de vlag bewaren
            // Alleen aantallen
            if(n>0)App.log(c,"STAMGEGEVENS","adressen zonder naam en telefoon: "+n+", telefoon naar bewoner "+naarBewoner+", naar organisatie "+naarOrganisatie+", in de naam "+inNaam);
            return new JSONObject().put("aangepast",n);
        });
        adresAlleenKlaar=true;return uit;
    }
    static JSONObject adressenKoppelen(Context c,SecretKey key,MasterSession session,String token)throws Exception{
        if(adressenKlaar)return new JSONObject().put("gekoppeld",0);
        JSONObject uit=transaction(c,key,session,token,(db,k,h)->{
            if(h.optBoolean("adressenGekoppeld"))return new JSONObject().put("gekoppeld",0);
            h.put("adressenGekoppeld",true); // vooraf: elke append hieronder bewaart het controlepunt mét de vlag
            java.util.Map<String,String> sleutels=adresSleutels(db,k);int n=0,overgeslagen=0;
            JSONArray alle=records(db,k);
            for(int i=0;i<alle.length();i++){JSONObject p=alle.getJSONObject(i);
                if(!"persoon".equals(p.getString("type")))continue;JSONObject f=p.getJSONObject("fields");
                if(!f.optString("woonadres").isEmpty()||!MasterAdressen.heeftAdres(f))continue;
                JSONObject vol=record(db,k,p.getString("id"));
                java.util.List<String> anders;
                // MasterError komt vóór er iets geschreven is (maximum aantal, ongeldig): deze persoon dan overslaan
                try{anders=woonadres(c,db,k,h,vol.getJSONObject("fields"),sleutels);}catch(MasterError niet){overgeslagen++;continue;}
                rewrite(c,db,k,h,vol,"address_link",new JSONArray(anders));n++;
            }
            if(n==0)append(db,k,h,"address_link","masterdata","",null,null); // ook zonder koppeling de vlag bewaren
            return new JSONObject().put("gekoppeld",n).put("overgeslagen",overgeslagen);
        });
        adressenKlaar=true;return uit;
    }
    /** Gekozen foto-velden van document en eigenaar worden samen bewaard of samen teruggedraaid. */
    static JSONObject scanSave(Context c,SecretKey key,MasterSession session,String token,JSONObject input)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject doc=record(db,k,input.getString("documentId")),owner=record(db,k,input.getString("personId"));
            if(!"identiteit".equals(doc.getString("type"))||!"persoon".equals(owner.getString("type"))||!owner.getString("id").equals(doc.getJSONObject("fields").optString("persoon")))throw new MasterError(Taal.T("Kies een gekoppelde persoon"));
            if(doc.getLong("revision")!=input.getLong("documentRevision")||owner.getLong("revision")!=input.getLong("personRevision"))throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONObject df=input.getJSONObject("document"),pf=input.getJSONObject("persoon");
            mergeScan(doc,df,new String[]{"documentsoort","document","geldig","uitgifteland","afgifte","afgegevenDoor","categorieen"});
            mergeScan(owner,pf,new String[]{"naam","voornamen","geboortedatum","geslacht","nationaliteit","bsn"});
            if(input.has("label"))doc.put("label",input.getString("label"));
            JSONObject out=saveRecord(c,db,k,h,doc);
            if(pf.length()>0)saveRecord(c,db,k,h,owner);
            return out;
        });
    }
    private static void mergeScan(JSONObject record,JSONObject patch,String[] allowed)throws Exception{
        java.util.Set<String> keys=new java.util.HashSet<>(java.util.Arrays.asList(allowed));
        for(java.util.Iterator<String> it=patch.keys();it.hasNext();){String name=it.next();Object value=patch.get(name);
            if(!keys.contains(name)||!(value instanceof String))throw new MasterError(Taal.T("Ongeldige stamgegevens"));
            record.getJSONObject("fields").put(name,value);
        }
    }
    static JSONObject delete(Context c,SecretKey key,MasterSession session,String token,String id,long revision)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(r.getLong("revision")!=revision)throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            try(Cursor cur=db.rawQuery("SELECT id FROM records",null)){while(cur.moveToNext()){JSONObject other=record(db,k,cur.getString(0)),f=other.getJSONObject("fields");if(id.equals(f.optString("persoon"))||id.equals(f.optString("vanPersoon"))||id.equals(f.optString("naarPersoon")))throw new MasterError(Taal.T("Verwijder of ontkoppel eerst gekoppelde documenten, relaties of het app-profiel"));
                if(id.equals(f.optString("woonadres")))throw new MasterError(Taal.T("Op dit adres woont nog iemand; kies bij die persoon eerst een ander adres"));
                if("formulier".equals(other.getString("type")))for(String field:MasterFormProfile.FIELDS)if(MasterFormProfile.reference(field)!=null&&id.equals(f.optString(field)))throw new MasterError(Taal.T("Dit stamgegeven wordt gebruikt in vaste formuliergegevens; pas die eerst aan"));}}
            MasterAppContext.invalidate(c);
            db.delete("records","id=?",new String[]{id});oudWis(db,id,null);append(db,k,h,"delete","masterdata","",r,null);return new JSONObject().put("ok",true);
        });
    }
    static JSONObject use(Context c,SecretKey key,MasterSession session,String token,String id,long revision,String source,String role,JSONArray wanted,boolean consent)throws Exception{
        if("masterdata".equals(source))throw new MasterError(Taal.T("Kies een toepassingsonderdeel voor het overnemen"));
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(revision!=r.getLong("revision"))throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONObject projected=MasterSchema.selected(MasterContacts.withLive(c,r),source,role,wanted);
            for(int i=0;i<wanted.length();i++)if(MasterSchema.sensitive(wanted.getString(i))&&!consent)throw new MasterError(Taal.T("Bevestig het overnemen van identiteitsgegevens"));
            append(db,k,h,"use",source,role,r,names(projected));return new JSONObject().put("fields",projected).put("source",source).put("role",role).put("record",summary(r));
        });
    }
    static JSONObject formProfile(Context c,SecretKey key,MasterSession session,String token,String id,long revision,boolean consent)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(revision!=r.getLong("revision"))throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONObject out=MasterFormProfile.resolve(r,ref->MasterContacts.withLive(c,record(db,k,ref)),records(db,k),consent,
                    (rec,role,fields)->append(db,k,h,"use","formulieren",role,rec,fields),
                    (rec,role)->append(db,k,h,"relation_use","formulieren",role,rec,new JSONArray().put("relatie")));
            return out.put("record",summary(r));
        });
    }
    /** Verloopcontrole voor een nieuwe reis: welke gekozen reisdocumenten verlopen vóór of kort na de laatste reisdag. */
    static JSONObject formExpiry(Context c,SecretKey key,MasterSession session,String token,String id,long revision,String van,String tot,boolean consent)throws Exception{
        if(tot==null||van==null||!MasterSchema.validDate(tot)||!MasterSchema.validDate(van))throw new MasterError(Taal.T("Vul een geldige datum in"));
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(revision!=r.getLong("revision"))throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONArray out=MasterFormProfile.expiry(r,ref->record(db,k,ref),van,tot,consent,(rec,role)->append(db,k,h,"expiry_check","formulieren",role,rec,new JSONArray().put("geldig")));
            return new JSONObject().put("warnings",out);
        });
    }
    static void consumerEvent(Context c,SecretKey key,MasterSession session,String token,String source,String action,Commit commit)throws Exception{
        if(!"formulieren".equals(source)&&!"idcopy".equals(source))throw new MasterError(Taal.T("Dit onderdeel heeft geen toegang tot stamgegevens"));
        transaction(c,key,session,token,(db,k,h)->{append(db,k,h,action,source,"",null,null);return new JSONObject();},commit);
    }
    /** Herkennen uit een foto starten voor een persoon: alleen controleren en in het logboek zetten. */
    static void scanStart(Context c,SecretKey key,MasterSession session,String token,String id)throws Exception{
        transaction(c,key,session,token,(db,k,h)->{JSONObject r=record(db,k,id);if(!"persoon".equals(r.getString("type")))throw new MasterError(Taal.T("Kies een gekoppelde persoon"));
            append(db,k,h,"scan","masterdata","",r,null);return new JSONObject();});
    }
    /**
     * Nieuw identiteitsdocument bij de persoon, met een kaartfoto als de bron een losse afbeelding leverde.
     * De commit-controle (nog dezelfde keuze, venster en sessie) gaat vóór het vastleggen.
     */
    static JSONObject scanCreate(Context c,SecretKey key,MasterSession session,String token,String person,String soort,JSONObject images,Commit commit)throws Exception{
        for(java.util.Iterator<String> sides=images.keys();sides.hasNext();){
            String side=sides.next();
            if(!side.equals("front")&&!side.equals("back"))throw new MasterError(Taal.T("Kies de voorzijde of achterzijde"));
            String image=images.getString(side);
            if(!image.startsWith("data:image/jpeg;base64,")||image.length()>MasterPhotos.MAX_DATA)throw new MasterError(Taal.T("De kaartfoto is te groot"));
        }
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject p=record(db,k,person);if(!"persoon".equals(p.getString("type")))throw new MasterError(Taal.T("Kies een gekoppelde persoon"));
            if(number(db,"SELECT COUNT(*) FROM records")>=2000)throw new MasterError(Taal.T("Maximaal 2000 stamgegevens"));
            String word="paspoort".equals(soort)?"Paspoort":"identiteitskaart".equals(soort)?"Identiteitskaart":"rijbewijs".equals(soort)?"Rijbewijs":"verblijfsdocument".equals(soort)?"Verblijfsdocument":"Document";
            String label=Taal.t(c,"{soort} {naam}","soort",Taal.t(c,word),"naam",p.getString("label"));if(label.length()>120)label=label.substring(0,120);
            JSONObject fields=new JSONObject().put("persoon",person);if(!soort.isEmpty())fields.put("documentsoort",soort);
            JSONObject clean=MasterSchema.clean(new JSONObject().put("type","identiteit").put("label",label).put("fields",fields));
            String id=java.util.UUID.randomUUID().toString();long now=System.currentTimeMillis();
            JSONObject r=new JSONObject(clean.toString()).put("id",id).put("revision",1).put("created",now).put("updated",now);
            if(images.length()>0)r.put("images",images);
            ContentValues values=new ContentValues();values.put("id",id);values.put("rev",1);values.put("body",MasterCipher.encrypt(k,"record/"+id+"/1",bytes(r)));
            MasterAppContext.invalidate(c);db.insertOrThrow("records",null,values);
            JSONArray changed=names(r.getJSONObject("fields"));changed.put("label");
            append(db,k,h,"create","masterdata","",r,changed);
            if(images.length()>0)append(db,k,h,"photo_add","masterdata","",r,names(images));
            return new JSONObject().put("id",id).put("revision",1);
        },commit);
    }
    /** Bewaarde kaartfoto lezen om er gegevens uit te herkennen (eigen regel in het logboek: "Gegevens herkend uit kaartfoto"). */
    static JSONObject photoScan(Context c,SecretKey key,MasterSession session,String token,String id,long revision,String side)throws Exception{
        if(!side.equals("front")&&!side.equals("back"))throw new MasterError(Taal.T("Kies de voorzijde of achterzijde"));
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(!r.getString("type").equals("identiteit"))throw new MasterError(Taal.T("Kaartfoto’s horen bij een identiteitsdocument"));
            if(r.getLong("revision")!=revision)throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONObject images=r.optJSONObject("images");append(db,k,h,"photo_scan","masterdata","",r,new JSONArray().put(side));
            return new JSONObject().put("image",images==null?"":images.optString(side));
        });
    }
    static JSONObject photo(Context c,SecretKey key,MasterSession session,String token,String id,long revision,String side,String value,boolean read)throws Exception{
        return photo(c,key,session,token,id,revision,side,value,read,()->{});
    }
    static JSONObject photo(Context c,SecretKey key,MasterSession session,String token,String id,long revision,String side,String value,boolean read,Commit commit)throws Exception{
        if(!side.equals("front")&&!side.equals("back"))throw new MasterError(Taal.T("Kies de voorzijde of achterzijde"));
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(!r.getString("type").equals("identiteit"))throw new MasterError(Taal.T("Kaartfoto’s horen bij een identiteitsdocument"));
            if(r.getLong("revision")!=revision)throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONObject images=r.optJSONObject("images");if(images==null)images=new JSONObject();
            if(read){append(db,k,h,"photo_view","masterdata","",r,new JSONArray().put(side));return new JSONObject().put("image",images.optString(side)).put("id",id).put("revision",revision).put("side",side);}
            oudWis(db,id,side); // een andere foto of geen foto meer: de eerdere versies horen daar niet meer bij
            if(value==null)images.remove(side);else{if(!value.startsWith("data:image/jpeg;base64,")||value.length()>MasterPhotos.MAX_DATA)throw new MasterError(Taal.T("De kaartfoto is te groot"));images.put(side,value);}
            long next=revision+1;r.put("images",images).put("revision",next).put("updated",System.currentTimeMillis());
            ContentValues v=new ContentValues();v.put("rev",next);v.put("body",MasterCipher.encrypt(k,"record/"+id+"/"+next,bytes(r)));db.update("records",v,"id=?",new String[]{id});
            append(db,k,h,value==null?"photo_delete":"photo_add","masterdata","",r,new JSONArray().put(side));return new JSONObject().put("id",id).put("revision",next);
        },commit);
    }
    /**
     * Een kaartfoto bewerken (bijsnijden, draaien, rechtzetten, lichter; FotoOps uit Foto bewerken): de bewaarde foto
     * wordt in het geheugen bewerkt en vervangen. In Activiteiten als Kaartfoto bewerkt.
     */
    static JSONObject photoEdit(Context c,SecretKey key,MasterSession session,String token,String id,long revision,String side,FotoOps ops)throws Exception{
        if(!side.equals("front")&&!side.equals("back"))throw new MasterError(Taal.T("Kies de voorzijde of achterzijde"));
        if(ops.vlakken.length>0)throw new MasterError(Taal.T("Ongeldige bewerking"));
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(!r.getString("type").equals("identiteit"))throw new MasterError(Taal.T("Kaartfoto’s horen bij een identiteitsdocument"));
            if(r.getLong("revision")!=revision)throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONObject images=r.optJSONObject("images");String oud=images==null?"":images.optString(side,"");
            if(!oud.startsWith("data:image/jpeg;base64,"))throw new MasterError(Taal.T("Voeg eerst een foto van het document toe"));
            byte[] bytes=android.util.Base64.decode(oud.substring(oud.indexOf(',')+1),android.util.Base64.DEFAULT);
            String nieuw;android.graphics.Bitmap b=null,uit=null;
            try{b=FotoBewerk.lees(bytes,2000);uit=FotoBewerk.toepassen(b,ops,1600);nieuw=MasterPhotos.normalize(FotoBewerk.jpeg(uit,92));}
            catch(FotoOps.Fout f){throw new MasterError(f.getMessage());}
            finally{java.util.Arrays.fill(bytes,(byte)0);if(b!=null)b.recycle();if(uit!=null)uit.recycle();}
            if(nieuw.length()>MasterPhotos.MAX_DATA)throw new MasterError(Taal.T("De kaartfoto is te groot"));
            oudBewaar(db,k,id,side,oud);images.put(side,nieuw);
            long next=revision+1;r.put("images",images).put("revision",next).put("updated",System.currentTimeMillis());
            ContentValues v=new ContentValues();v.put("rev",next);v.put("body",MasterCipher.encrypt(k,"record/"+id+"/"+next,bytes(r)));db.update("records",v,"id=?",new String[]{id});
            append(db,k,h,"photo_edit","masterdata","",r,new JSONArray().put(side));return new JSONObject().put("id",id).put("revision",next).put("side",side);
        });
    }
    // ---------- eerdere versies van een kaartfoto (na bewerken), om terug te kunnen ----------
    /** Zoveel eerdere versies per kant; de oudste gaat weg. Elk versleuteld, in een eigen rij (een rij blijft klein). */
    static final int MAX_OUD=5;
    private static void oudBewaar(SQLiteDatabase db,SecretKey key,String id,String side,String image)throws Exception{
        String k=java.util.UUID.randomUUID().toString();ContentValues v=new ContentValues();
        v.put("id",id);v.put("side",side);v.put("t",System.currentTimeMillis());v.put("k",k);
        v.put("body",MasterCipher.encrypt(key,"foto-oud/"+id+"/"+k,image.getBytes(java.nio.charset.StandardCharsets.UTF_8)));
        db.insertOrThrow("fotos_oud",null,v);
        db.execSQL("DELETE FROM fotos_oud WHERE id=? AND side=? AND n NOT IN (SELECT n FROM fotos_oud WHERE id=? AND side=? ORDER BY n DESC LIMIT "+MAX_OUD+")",new Object[]{id,side,id,side});
    }
    private static void oudWis(SQLiteDatabase db,String id,String side){
        if(side==null)db.delete("fotos_oud","id=?",new String[]{id});else db.delete("fotos_oud","id=? AND side=?",new String[]{id,side});
    }
    private static JSONObject identiteit(SQLiteDatabase db,SecretKey k,String id)throws Exception{
        JSONObject r=record(db,k,id);if(!r.getString("type").equals("identiteit"))throw new MasterError(Taal.T("Kaartfoto’s horen bij een identiteitsdocument"));return r;
    }
    /** Welke eerdere versies er zijn: {front:[{n,t}],back:[…]}, nieuwste eerst. Alleen nummers en tijden. */
    static JSONObject photoVersions(Context c,SecretKey key,MasterSession session,String token,String id)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{
            identiteit(db,k,id);JSONObject out=new JSONObject().put("id",id).put("front",new JSONArray()).put("back",new JSONArray());
            try(Cursor cur=db.rawQuery("SELECT n,side,t FROM fotos_oud WHERE id=? ORDER BY n DESC",new String[]{id})){
                while(cur.moveToNext()){JSONArray l=out.optJSONArray(cur.getString(1));if(l!=null)l.put(new JSONObject().put("n",cur.getLong(0)).put("t",cur.getLong(2)));}
            }
            return out;
        });
    }
    private static String oudLees(SQLiteDatabase db,SecretKey k,String id,String side,long n)throws Exception{
        try(Cursor cur=db.rawQuery("SELECT k,body FROM fotos_oud WHERE n=? AND id=? AND side=?",new String[]{String.valueOf(n),id,side})){
            if(!cur.moveToFirst())throw new MasterError(Taal.T("Deze versie bestaat niet meer"));
            String image=new String(MasterCipher.decrypt(k,"foto-oud/"+id+"/"+cur.getString(0),cur.getBlob(1)),java.nio.charset.StandardCharsets.UTF_8);
            if(!image.startsWith("data:image/jpeg;base64,")||image.length()>MasterPhotos.MAX_DATA)throw new MasterError(Taal.T("Deze versie bestaat niet meer"));
            return image;
        }
    }
    /** Een eerdere versie bekijken (in Activiteiten als Kaartfoto bekeken). */
    static JSONObject photoVersion(Context c,SecretKey key,MasterSession session,String token,String id,String side,long n)throws Exception{
        if(!side.equals("front")&&!side.equals("back"))throw new MasterError(Taal.T("Kies de voorzijde of achterzijde"));
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=identiteit(db,k,id);String image=oudLees(db,k,id,side,n);
            append(db,k,h,"photo_view","masterdata","",r,new JSONArray().put(side));
            return new JSONObject().put("id",id).put("side",side).put("n",n).put("image",image);
        });
    }
    /** Een eerdere versie terugzetten: de foto van nu wordt zelf een eerdere versie, zodat ook dit terug te draaien is. */
    static JSONObject photoRestore(Context c,SecretKey key,MasterSession session,String token,String id,long revision,String side,long n)throws Exception{
        if(!side.equals("front")&&!side.equals("back"))throw new MasterError(Taal.T("Kies de voorzijde of achterzijde"));
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=identiteit(db,k,id);
            if(r.getLong("revision")!=revision)throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            String terug=oudLees(db,k,id,side,n);
            JSONObject images=r.optJSONObject("images");if(images==null)images=new JSONObject();String nu=images.optString(side,"");
            db.delete("fotos_oud","n=?",new String[]{String.valueOf(n)});
            if(nu.startsWith("data:image/jpeg;base64,"))oudBewaar(db,k,id,side,nu);
            images.put(side,terug);
            long next=revision+1;r.put("images",images).put("revision",next).put("updated",System.currentTimeMillis());
            ContentValues v=new ContentValues();v.put("rev",next);v.put("body",MasterCipher.encrypt(k,"record/"+id+"/"+next,bytes(r)));db.update("records",v,"id=?",new String[]{id});
            append(db,k,h,"photo_restore","masterdata","",r,new JSONArray().put(side));return new JSONObject().put("id",id).put("revision",next).put("side",side);
        });
    }
    /** Voor- en achterkant omwisselen (staat er maar één, dan gaat die naar de andere kant). */
    static JSONObject photoSwap(Context c,SecretKey key,MasterSession session,String token,String id,long revision)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(!r.getString("type").equals("identiteit"))throw new MasterError(Taal.T("Kaartfoto’s horen bij een identiteitsdocument"));
            if(r.getLong("revision")!=revision)throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONObject images=r.optJSONObject("images");if(images==null)images=new JSONObject();
            String voor=images.optString("front",""),achter=images.optString("back","");
            if(voor.isEmpty()&&achter.isEmpty())throw new MasterError(Taal.T("Voeg eerst een foto van het document toe"));
            images.remove("front");images.remove("back");if(!achter.isEmpty())images.put("front",achter);if(!voor.isEmpty())images.put("back",voor);
            // de eerdere versies wisselen mee van kant
            db.execSQL("UPDATE fotos_oud SET side=CASE side WHEN 'front' THEN 'back' ELSE 'front' END WHERE id=?",new Object[]{id});
            long next=revision+1;r.put("images",images).put("revision",next).put("updated",System.currentTimeMillis());
            ContentValues v=new ContentValues();v.put("rev",next);v.put("body",MasterCipher.encrypt(k,"record/"+id+"/"+next,bytes(r)));db.update("records",v,"id=?",new String[]{id});
            append(db,k,h,"photo_swap","masterdata","",r,names(images));return new JSONObject().put("id",id).put("revision",next);
        });
    }
    /**
     * Kaartfoto's van een identiteitsdocument als bron voor ID-kopie afschermen. Elke gelezen kant staat in Activiteiten als
     * Kaartfoto bekeken door ID-kopie afschermen. Geeft {sides:[{side,image}], soort} (alleen de documentsoort, geen nummers).
     */
    static JSONObject idCopySource(Context c,SecretKey key,MasterSession session,String token,String id,long revision)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{
            JSONObject r=record(db,k,id);if(!r.getString("type").equals("identiteit"))throw new MasterError(Taal.T("Kaartfoto’s horen bij een identiteitsdocument"));
            if(r.getLong("revision")!=revision)throw new MasterError(Taal.T("Deze gegevens zijn intussen gewijzigd; laad ze opnieuw"));
            JSONObject images=r.optJSONObject("images");JSONArray sides=new JSONArray(),read=new JSONArray();
            for(String side:new String[]{"front","back"}){String v=images==null?"":images.optString(side);if(v.startsWith("data:image/jpeg;base64,")){sides.put(new JSONObject().put("side",side).put("image",v));read.put(side);}}
            if(sides.length()==0)throw new MasterError(Taal.T("Voeg eerst een foto van het document toe"));
            append(db,k,h,"photo_view","idcopy","",r,read);
            JSONObject f=r.optJSONObject("fields");
            return new JSONObject().put("sides",sides).put("soort",f==null?"":f.optString("documentsoort"));
        });
    }
    static JSONObject formRelation(Context c,SecretKey key,MasterSession session,String token,String child,String companion,String role)throws Exception{
        MasterSchema.context("formulieren",role);if(!role.startsWith("begeleider"))throw new MasterError(Taal.T("Deze gegevens passen niet bij dit onderdeel"));
        return transaction(c,key,session,token,(db,k,h)->{
            person(db,k,child);person(db,k,companion);java.util.Set<String> matches=new java.util.LinkedHashSet<>();JSONArray all=records(db,k);
            for(int i=0;i<all.length();i++){JSONObject r=all.getJSONObject(i);if(!r.getString("type").equals("relatie"))continue;String code=MasterIdentity.between(r,child,companion);if(!code.isEmpty()){matches.add(code);append(db,k,h,"relation_use","formulieren",role,r,new JSONArray().put("relatie"));}}
            return new JSONObject().put("relation",matches.size()==1?matches.iterator().next():"");
        });
    }
    static JSONObject audit(Context c,SecretKey key,MasterSession session,String token,long before)throws Exception{
        return transaction(c,key,session,token,(db,k,h)->{
            if(before<=0)append(db,k,h,"audit","masterdata","",null,null);
            long end=before<=0?h.getLong("seq"):Math.min(before-1,h.getLong("seq"));long start=Math.max(1,end-99);
            JSONArray result=new JSONArray();String previous=start<=1?"":MasterCipher.hash(eventBlob(db,start-1));long expected=start;
            try(Cursor cur=db.rawQuery("SELECT seq,body FROM events WHERE seq>=? AND seq<=? ORDER BY seq",new String[]{Long.toString(start),Long.toString(end)})){
                while(cur.moveToNext()){
                    long seq=cur.getLong(0);JSONObject e=decode(MasterCipher.decrypt(k,"event/"+seq,cur.getBlob(1)));
                    if(seq!=expected++||!e.getString("prev").equals(previous)||e.getLong("seq")!=seq)throw integrity();previous=MasterCipher.hash(cur.getBlob(1));result.put(e);
                }
            }
            return new JSONObject().put("events",result).put("before",start).put("more",start>1);
        });
    }
    static void reset(Context c)throws Exception{
        synchronized(LOCK){MasterSession.invalidateAll();MasterAppContext.reset(c);MasterKeys.remove();File dir=file(c).getParentFile();File[] files=dir.listFiles();boolean ok=true;if(files!=null)for(File f:files)if(!f.delete()&&f.exists())ok=false;if(dir.exists()&&!dir.delete())ok=false;if(!ok)throw new MasterError(Taal.T("Wissen is niet afgerond; probeer opnieuw"));}
        Pakketten.stamWeg(c); // ook de kopie van je postcode in Pakketten
    }
}
