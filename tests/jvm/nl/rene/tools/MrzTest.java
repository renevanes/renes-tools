package nl.rene.tools;

import nl.rene.kern.Logboek;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.file.Files;
import java.util.List;
import javax.imageio.ImageIO;
import org.json.JSONObject;

/** Strook (MRZ) lezen: controlecijfers, ontleden, verbeteren en herkennen in foto's (tests/jvm/mrz, verzonnen gegevens). */
public class MrzTest {
    static void check(boolean ok,String reason){if(!ok)throw new AssertionError(reason);}
    static Mrz.Result photo(String name)throws Exception{
        BufferedImage im=ImageIO.read(new File("tests/jvm/mrz/"+name));int w=im.getWidth(),h=im.getHeight();int[] p=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){int c=im.getRGB(x,y);p[y*w+x]=((c>>16&255)*30+(c>>8&255)*59+(c&255)*11)/100;}
        long t=System.nanoTime();Mrz.Result r=MrzOcr.read(p,w,h);System.out.println("  "+name+": "+(System.nanoTime()-t)/1_000_000+" ms"+(r==null?" (niets)":" "+r.format.name+" geldig "+r.valid()+"/4, afwijking "+String.format("%.1f",r.mean)));
        return r;
    }
    /** Dunnere, blekere lijnen: per pixel deels het lichtste in een venster van r (zoals een gelaserde strook op een foto). */
    static int[] dunner(int[] p,int w,int h,int r,int licht){
        int[] q=new int[w*h];
        for(int y=0;y<h;y++)for(int x=0;x<w;x++){int m=0;for(int dy=-r;dy<=r;dy++)for(int dx=-r;dx<=r;dx++){int yy=Math.min(h-1,Math.max(0,y+dy)),xx=Math.min(w-1,Math.max(0,x+dx));m=Math.max(m,p[yy*w+xx]);}q[y*w+x]=(p[y*w+x]*(100-licht)+m*licht)/100;}
        return q;
    }
    public static void main(String[] args)throws Exception{
        // ICAO 9303 deel 5 en 4: de voorbeelden uit de norm
        Mrz.Result td1=Mrz.parse("I<UTOD231458907<<<<<<<<<<<<<<<","7408122F1204159UTO<<<<<<<<<<<6","ERIKSSON<<ANNA<MARIA<<<<<<<<<<");
        check(td1!=null&&td1.usable()&&td1.compositeOk,"TD1-voorbeeld klopt");
        Mrz.Result td3=Mrz.parse("P<UTOERIKSSON<<ANNA<MARIA<<<<<<<<<<<<<<<<<<<","L898902C36UTO7408122F1204159ZE184226B<<<<<10");
        check(td3!=null&&td3.usable()&&td3.compositeOk,"TD3-voorbeeld klopt");
        check(Mrz.digit("D23145890")==7&&Mrz.digit("740812")==2&&Mrz.digit("120415")==9,"controlecijfers 7-3-1");
        JSONObject f=Mrz.fields(td1,"2026-11-08");JSONObject doc=f.getJSONObject("document"),per=f.getJSONObject("persoon");
        check("D23145890".equals(doc.getString("document"))&&"2012-04-15".equals(doc.getString("geldig"))&&"identiteitskaart".equals(doc.getString("documentsoort")),"documentvelden TD1");
        check("Eriksson".equals(per.getString("naam"))&&"Anna Maria".equals(per.getString("voornamen"))&&"1974-08-12".equals(per.getString("geboortedatum"))&&"V".equals(per.getString("geslacht")),"persoonsvelden TD1");
        check("paspoort".equals(Mrz.fields(td3,"2026-11-08").getJSONObject("document").getString("documentsoort")),"paspoort herkend");
        // Een strook in een afwijkend lettertype (gelaserd paspoort): de tekens lijken minder op OCR-B (hoge afwijking), maar de
        // drie controlecijfers kloppen zonder verbetering: bruikbaar; namen en landen zijn dan een voorstel (twijfel)
        char[][] tt={td3.line(0).toCharArray(),td3.line(1).toCharArray()};
        Mrz.Result laser=new Mrz.Result(Mrz.TD3,tt,26.9*88,new java.util.HashSet<>());
        check(laser.usable()&&laser.afwijkend()&&!laser.sure(),"afwijkend lettertype met kloppende controlecijfers is bruikbaar");
        org.json.JSONArray twl=Mrz.fields(laser,"2026-11-08").getJSONArray("twijfel");
        check(twl.toString().contains("naam")&&twl.toString().contains("voornamen")&&!twl.toString().contains("document")&&!twl.toString().contains("geboortedatum"),"namen niet vooraf aangevinkt: "+twl);
        check("L898902C3".equals(Mrz.fields(laser,"2026-11-08").getJSONObject("document").getString("document")),"documentnummer uit de strook");
        check(!new Mrz.Result(Mrz.TD3,tt,26.9*88,new java.util.HashSet<>(java.util.Arrays.asList("doc"))).usable(),"verbeterd en afwijkend: niet bruikbaar");
        check(!new Mrz.Result(Mrz.TD3,tt,45.0*88,new java.util.HashSet<>()).usable(),"te grote afwijking: niet bruikbaar");
        char[][] fout={td3.line(0).toCharArray(),td3.line(1).toCharArray()};fout[1][27]='0';
        check(!new Mrz.Result(Mrz.TD3,fout,26.9*88,new java.util.HashSet<>()).usable(),"afwijkend en een controlecijfer fout: niet bruikbaar");
        // Onzin die toevallig de drie controlecijfers haalt: datums die niet bestaan of een code die niet bij het formaat past
        char[][] maand={td3.line(0).toCharArray(),td3.line(1).toCharArray()};
        "741312".getChars(0,6,maand[1],13);maand[1][19]=(char)('0'+Mrz.digit("741312"));
        Mrz.Result maandFout=new Mrz.Result(Mrz.TD3,maand,26.9*88,new java.util.HashSet<>());
        check(maandFout.birthOk&&!maandFout.usable(),"maand 13 met kloppend controlecijfer: afwijkend niet bruikbaar");
        check(new Mrz.Result(Mrz.TD3,maand,3.0*88,new java.util.HashSet<>()).usable(),"in OCR-B blijft het zoals het was");
        char[][] code={td3.line(0).toCharArray(),td3.line(1).toCharArray()};code[0][0]='I';
        check(!new Mrz.Result(Mrz.TD3,code,26.9*88,new java.util.HashSet<>()).usable(),"een paspoortstrook die niet met P begint: afwijkend niet bruikbaar");
        check(Mrz.Result.datum("000229".toCharArray(),0)&&!Mrz.Result.datum("010229".toCharArray(),0)&&!Mrz.Result.datum("7408A2".toCharArray(),0),"datums");
        check(Mrz.fields(laser,"2026-11-08").getBoolean("afwijkend")&&!Mrz.fields(td3,"2026-11-08").getBoolean("afwijkend"),"afwijkend doorgegeven");
        // Een lezing in OCR-B gaat voor een afwijkende, ook als die meer controlecijfers haalt
        Mrz.Result ocrb=new Mrz.Result(Mrz.TD3,tt,5.0*88,new java.util.HashSet<>());
        check(MrzOcr.better(ocrb,laser)&&!MrzOcr.better(laser,ocrb),"OCR-B gaat voor afwijkend");
        check(Mrz.parse("I<UTOD231458908<<<<<<<<<<<<<<<","7408122F1204159UTO<<<<<<<<<<<6","ERIKSSON<<ANNA<MARIA<<<<<<<<<<").docOk==false,"fout controlecijfer gezien");
        // Eeuw van de geboortedatum, achternaam met tussenvoegsel, BSN alleen met 11-proef
        check("2015-02-03".equals(Mrz.birth("150203","2026-11-08"))&&"1980-01-01".equals(Mrz.birth("800101","2026-11-08"))&&"".equals(Mrz.birth("991340","2026-11-08"))&&"1926-12-31".equals(Mrz.birth("261231","2026-11-08")),"geboortedatum, nooit in de toekomst");
        check("Le".equals(Mrz.words("LE",true))&&"le Minh".equals(Mrz.words("LE<MINH",true)),"tussenvoegsel alleen met een woord erachter");
        check("de Vries".equals(Mrz.words("DE<VRIES",true))&&"van der Berg".equals(Mrz.words("VAN<DER<BERG",true))&&"Willem Jan".equals(Mrz.words("WILLEM<JAN<<<",false)),"namen");
        check(Mrz.bsn("111222333")&&!Mrz.bsn("123456789")&&!Mrz.bsn("12345678"),"11-proef");
        check("Nederland".equals(Mrz.country("NLD",1))&&"Nederlandse".equals(Mrz.country("NLD",2))&&"UTO".equals(Mrz.country("UTO",2)),"landen");
        // Verbeteren: een twijfelgeval (8 of B) wordt door het controlecijfer beslist
        String[] l={"I<UTOD231458907<<<<<<<<<<<<<<<","7408122F1204159UTO<<<<<<<<<<<6","ERIKSSON<<ANNA<MARIA<<<<<<<<<<"};
        Mrz.Pos[][] p=new Mrz.Pos[3][30];for(int i=0;i<3;i++)for(int j=0;j<30;j++)p[i][j]=Mrz.Pos.sure(l[i].charAt(j));
        p[0][11]=new Mrz.Pos(new char[]{'B','8'},new double[]{1.0,1.2});
        Mrz.Result fixed=Mrz.decode(Mrz.TD1,p);check(fixed.usable()&&fixed.line(0).equals(l[0]),"documentnummer verbeterd met de tweede keus");
        p[1][3]=new Mrz.Pos(new char[]{'O','8'},new double[]{1.0,1.3});check(Mrz.decode(Mrz.TD1,p).line(1).equals(l[1]),"op een cijferpositie geen letter");

        // Review: een ontbrekend teken wordt nooit gegokt, een verbetering is nooit "zeker", geslacht alleen M/F/X/<.
        String[] p3={"P<NLDDE<VRIES<<WILLEM<JAN<<<<<<<<<<<<<<<<<<<",null};
        String dn="NW3RP8K25",l2=dn+Mrz.digit(dn)+"NLD800101"+Mrz.digit("800101")+"M340315"+Mrz.digit("340315")+"<<<<<<<<<<<<<<<";l2=l2+Mrz.digit(l2.substring(0,10)+l2.substring(13,20)+l2.substring(21,43));p3[1]=l2;
        check(Mrz.parse(p3).sure(),"zelfgemaakte paspoortstrook klopt");
        Mrz.Pos[][] q=new Mrz.Pos[2][44];for(int i=0;i<2;i++)for(int j=0;j<44;j++)q[i][j]=Mrz.Pos.sure(p3[i].charAt(j));
        q[1][0]=Mrz.Pos.unknown();Mrz.Result miss=Mrz.decode(Mrz.TD3,q);check(!miss.usable()&&!miss.docOk,"ontbrekend teken in het documentnummer: niet bruikbaar");
        q[1][0]=Mrz.Pos.sure('N');q[1][14]=new Mrz.Pos(new char[]{'6','0'},new double[]{2,3});q[1][19]=new Mrz.Pos(new char[]{Character.forDigit(Mrz.digit("800101"),10),'5'},new double[]{2,9});
        Mrz.Result rep=Mrz.decode(Mrz.TD3,q);check(rep.usable()&&!rep.sure()&&rep.repaired.contains("birth"),"verbeterde geboortedatum: bruikbaar maar niet zeker");
        check(Mrz.fields(rep,"2026-11-08").getJSONArray("twijfel").toString().contains("geboortedatum"),"twijfel doorgegeven");
        q[1][14]=Mrz.Pos.sure('0');q[1][19]=new Mrz.Pos(new char[]{'3','9'},new double[]{2,30});check(!Mrz.decode(Mrz.TD3,q).birthOk,"grote twijfel wordt niet verbeterd");
        q[1][19]=Mrz.Pos.sure(p3[1].charAt(19));q[1][20]=new Mrz.Pos(new char[]{'N','M'},new double[]{1,3});check(Mrz.decode(Mrz.TD3,q).line(1).charAt(20)=='M',"geslacht: N kan daar niet");
        // Herkennen in testbeelden (gemaakt met tools/mrz/MrzSjablonen.java)
        List<String> want=Files.readAllLines(new File("tests/jvm/mrz/verwacht.txt").toPath());
        for(String name:new String[]{"td1-recht.jpg","td1-scheef.jpg","td1-klein.jpg","td1-gedraaid.jpg","td1-ondersteboven.jpg"}){
            Mrz.Result r=photo(name);check(r!=null&&r.format==Mrz.TD1&&r.usable()&&r.compositeOk,name+": strook gelezen");
            for(int i=0;i<3;i++)check(r.line(i).equals(want.get(i)),name+" regel "+(i+1)+": "+r.line(i));
            JSONObject g=Mrz.fields(r,"2026-11-08");
            check("Jansen".equals(g.getJSONObject("persoon").getString("naam"))&&"Zoe Anna".equals(g.getJSONObject("persoon").getString("voornamen"))&&"NX7P41KD9".equals(g.getJSONObject("document").getString("document"))&&"2031-06-11".equals(g.getJSONObject("document").getString("geldig")),name+": velden");
        }
        Mrz.Result r=photo("td3-paspoort.jpg");check(r!=null&&r.format==Mrz.TD3&&r.usable()&&r.compositeOk,"paspoort gelezen");
        check(r.line(0).equals(want.get(4))&&r.line(1).equals(want.get(5)),"paspoortregels: "+r.line(0)+" / "+r.line(1));
        JSONObject g=Mrz.fields(r,"2026-11-08");check("de Vries".equals(g.getJSONObject("persoon").getString("naam"))&&"M".equals(g.getJSONObject("persoon").getString("geslacht"))&&"Nederlandse".equals(g.getJSONObject("persoon").getString("nationaliteit"))&&!g.getJSONObject("persoon").has("bsn"),"paspoortvelden");
        // Een grote telefoonfoto (3200 px breed) wordt precies naar de werkmaat verkleind, niet naar de helft.
        BufferedImage im=ImageIO.read(new File("tests/jvm/mrz/td1-klein.jpg"));int bw=3200,bh=im.getHeight()*3200/im.getWidth();
        BufferedImage big=new BufferedImage(bw,bh,BufferedImage.TYPE_INT_RGB);java.awt.Graphics2D gg=big.createGraphics();gg.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BILINEAR);gg.drawImage(im,0,0,bw,bh,null);
        int[] bp=new int[bw*bh];for(int y=0;y<bh;y++)for(int x=0;x<bw;x++){int c=big.getRGB(x,y);bp[y*bw+x]=((c>>16&255)*30+(c>>8&255)*59+(c&255)*11)/100;}
        check(new MrzOcr.Gray(bp,bw,bh).shrink(MrzOcr.MAX_SIDE).w==MrzOcr.MAX_SIDE,"verkleinen naar precies de werkmaat");
        Mrz.Result groot=MrzOcr.read(bp,bw,bh);check(groot!=null&&groot.usable()&&groot.line(0).equals(want.get(0)),"grote foto gelezen");
        // Dunne, bleke tekens (een gelaserde strook op een foto) vallen bij de strenge drempel in stukjes: de mildere tweede
        // ronde maakt ze weer leesbaar.
        java.util.List<String> sporen=new java.util.ArrayList<>();
        for(int[] dun:new int[][]{{1,80},{1,100},{2,50},{2,70},{2,50,30}}){
            BufferedImage ti=ImageIO.read(new File("tests/jvm/mrz/td3-paspoort.jpg"));int tw=ti.getWidth(),th=ti.getHeight();
            int[] tp=new int[tw*th];for(int y=0;y<th;y++)for(int x=0;x<tw;x++){int c=ti.getRGB(x,y);tp[y*tw+x]=((c>>16&255)*30+(c>>8&255)*59+(c&255)*11)/100;}
            int[] tq=dunner(tp,tw,th,dun[0],dun[1]);
            if(dun.length>2)for(int i=0;i<tq.length;i++)tq[i]+=(255-tq[i])*dun[2]/100; // ook nog fletser (naar wit)
            MrzOcr.Spoor ds=new MrzOcr.Spoor();MrzOcr.volg(ds);Mrz.Result dr;try{dr=MrzOcr.read(tq,tw,th);}finally{MrzOcr.volg(null);}
            check(dr!=null&&dr.usable()&&dr.line(0).equals(want.get(4))&&dr.line(1).equals(want.get(5)),"dunne tekens ("+dun[0]+"/"+dun[1]+") gelezen: "+ds.tekst());
            check(ds.mild>0&&ds.tekst().contains(", mild "),"de mildere ronde deed het: "+ds.tekst());
            sporen.add(ds.tekst());
        }
        Mrz.Result none=photo("zonder-strook.jpg");check(none==null||!none.usable(),"zonder strook niets bruikbaars");
        // Een schoon paspoort: de strenge ronde leest het, de mildere ronde draait niet
        MrzOcr.Spoor schoon=new MrzOcr.Spoor();MrzOcr.volg(schoon);try{photo("td3-paspoort.jpg");}finally{MrzOcr.volg(null);}
        check(schoon.mild==0&&!schoon.tekst().contains("mild"),"geen mildere ronde als het al lukt: "+schoon.tekst());
        // Spoor voor het logboek: aantallen en ja/nee, nooit tekens uit de strook
        MrzOcr.Spoor sp=new MrzOcr.Spoor();MrzOcr.volg(sp);
        try{photo("td3-paspoort.jpg");}finally{MrzOcr.volg(null);}
        String st=sp.tekst();
        check(st.contains("beelden 1")&&st.matches(".*regels 4[34]x.*")&&st.contains("beste TD3")&&st.contains("controle nr/geb/verv ja/ja/ja"),"spoor: "+st);
        for(String regel:new String[]{want.get(4),want.get(5)})for(String stuk:regel.split("<+"))check(stuk.length()<3||!st.contains(stuk),"spoor zonder tekens uit de strook: "+stuk);
        MrzOcr.Spoor leeg=new MrzOcr.Spoor();MrzOcr.volg(leeg);try{photo("zonder-strook.jpg");}finally{MrzOcr.volg(null);}
        check(leeg.tekst().startsWith("strook: beelden 1")&&!leeg.tekst().contains("ja/ja/ja"),"spoor zonder strook: "+leeg.tekst());
        // Alle sporen (ook met de mildere ronde en zonder strook): alleen vaste woorden en getallen, en het logboek laat ze zoals ze zijn
        sporen.add(st);sporen.add(leeg.tekst());sporen.add(schoon.tekst());
        for(String t:sporen){
            check(t.matches("strook: [a-z0-9 ,./x…()]*(beste TD[123] [a-z0-9 ,./x]*)?"),"spoor alleen met vaste woorden en getallen: "+t);
            check(Logboek.schoon(t).equals(t),"het logboek laat het spoor zoals het is: "+t);
            for(String regel:new String[]{want.get(4),want.get(5)})for(String stuk:regel.split("<+"))check(stuk.length()<3||!t.contains(stuk),"spoor zonder tekens uit de strook: "+stuk);
        }
        photo("td1-recht.jpg");check(sp.beelden==1,"zonder volg telt niets mee");
        System.out.println("Strook lezen: controlecijfers, ontleden, verbeteren en herkennen in foto's gecontroleerd");
    }
}
