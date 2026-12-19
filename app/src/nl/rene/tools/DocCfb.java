package nl.rene.tools;

import nl.rene.kern.Taal;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Lezer voor het oude Office-bestandsformaat (Compound File Binary, ook wel OLE2): de map met "streams" waarin Word 97–2003,
 * Excel 97–2003, PowerPoint 97–2003 en Outlook (.msg) hun gegevens zetten. Alleen lezen, met grenzen tegen kapotte of
 * kwaadaardige bestanden (kringen in de sectorketen, te grote streams). Zuiver Java (DocLezerTest).
 */
final class DocCfb {
    static final long MAX_STREAM = 64L * 1024 * 1024;
    private static final int VRIJ = -1, EINDE = -2;

    static final class Item { String naam; int soort, links = -1, rechts = -1, kind = -1, start; long grootte; String pad = ""; }

    final byte[] d;
    final int sector, mini;
    final long miniGrens;
    final int[] fat;
    int[] minifat = new int[0];
    final List<Item> items = new ArrayList<>();
    final Map<String, Item> paden = new HashMap<>();
    byte[] ministroom = new byte[0];

    static boolean is(byte[] b) {
        return b.length >= 512 && (b[0] & 0xff) == 0xD0 && (b[1] & 0xff) == 0xCF && (b[2] & 0xff) == 0x11 && (b[3] & 0xff) == 0xE0
                && (b[4] & 0xff) == 0xA1 && (b[5] & 0xff) == 0xB1 && (b[6] & 0xff) == 0x1A && (b[7] & 0xff) == 0xE1;
    }

    static int u16(byte[] b, int o) { return o + 1 < b.length && o >= 0 ? (b[o] & 0xff) | (b[o + 1] & 0xff) << 8 : 0; }
    static int i32(byte[] b, int o) { return o + 3 < b.length && o >= 0 ? (b[o] & 0xff) | (b[o + 1] & 0xff) << 8 | (b[o + 2] & 0xff) << 16 | (b[o + 3] & 0xff) << 24 : 0; }
    static long u32(byte[] b, int o) { return i32(b, o) & 0xffffffffL; }

    DocCfb(byte[] data) throws DocXml.Fout {
        if (!is(data)) throw new DocXml.Fout(Taal.T("Dit bestand is beschadigd"));
        d = data;
        int sh = u16(d, 0x1E), msh = u16(d, 0x20);
        if (sh != 9 && sh != 12 || msh != 6) throw new DocXml.Fout(Taal.T("Dit bestand is beschadigd"));
        sector = 1 << sh; mini = 1 << msh;
        miniGrens = u32(d, 0x38);
        int aantalFat = i32(d, 0x2C);
        int sectoren = (d.length - 512) / sector + 2;
        if (aantalFat < 0 || aantalFat > sectoren / (sector / 4) + 2) throw new DocXml.Fout(Taal.T("Dit bestand is beschadigd"));
        // De sectoren van de FAT: 109 in de kop, de rest via de DIFAT-keten
        List<Integer> fatSectoren = new ArrayList<>();
        for (int k = 0; k < 109 && fatSectoren.size() < aantalFat; k++) fatSectoren.add(i32(d, 0x4C + k * 4));
        int dif = i32(d, 0x44), lussen = 0;
        while (dif >= 0 && fatSectoren.size() < aantalFat && lussen++ < sectoren) {
            int o = offset(dif);
            for (int k = 0; k < sector / 4 - 1 && fatSectoren.size() < aantalFat; k++) fatSectoren.add(i32(d, o + k * 4));
            dif = i32(d, o + sector - 4);
        }
        int per = sector / 4;
        fat = new int[fatSectoren.size() * per];
        for (int k = 0; k < fatSectoren.size(); k++) {
            int o = offset(fatSectoren.get(k));
            for (int j = 0; j < per; j++) fat[k * per + j] = i32(d, o + j * 4);
        }
        // De mappen
        byte[] map = keten(i32(d, 0x30), Long.MAX_VALUE, false);
        for (int o = 0; o + 128 <= map.length && items.size() < 100_000; o += 128) {
            Item it = new Item();
            int lengte = Math.min(64, u16(map, o + 0x40));
            StringBuilder n = new StringBuilder();
            for (int k = 0; k + 1 < lengte - 1; k += 2) { char c = (char) u16(map, o + k); if (c == 0) break; n.append(c); }
            it.naam = n.toString();
            it.soort = map[o + 0x42] & 0xff;
            it.links = i32(map, o + 0x44); it.rechts = i32(map, o + 0x48); it.kind = i32(map, o + 0x4C);
            it.start = i32(map, o + 0x74);
            it.grootte = sector == 512 ? u32(map, o + 0x78) : (u32(map, o + 0x78) | (u32(map, o + 0x7C) << 32));
            items.add(it);
        }
        if (items.isEmpty() || items.get(0).soort != 5) throw new DocXml.Fout(Taal.T("Dit bestand is beschadigd"));
        // Kleine streams staan in de ministroom (die zelf in de stroom van de wortel staat)
        int mfStart = i32(d, 0x3C);
        if (mfStart >= 0) {
            byte[] mf = keten(mfStart, Long.MAX_VALUE, false);
            minifat = new int[mf.length / 4];
            for (int k = 0; k < minifat.length; k++) minifat[k] = i32(mf, k * 4);
        }
        Item wortel = items.get(0);
        ministroom = wortel.start >= 0 ? keten(wortel.start, Math.min(wortel.grootte, MAX_STREAM), false) : new byte[0];
        boom(wortel.kind, "", 0, new boolean[items.size()]);
    }

    private int offset(int s) { return 512 + s * sector; }

    /** De sectoren van een keten achter elkaar (hooguit max bytes); mini = in de ministroom. */
    private byte[] keten(int start, long max, boolean klein) {
        int grootte = klein ? mini : sector;
        int[] tabel = klein ? minifat : fat;
        java.io.ByteArrayOutputStream o = new java.io.ByteArrayOutputStream();
        int s = start, stappen = 0;
        boolean[] gezien = new boolean[tabel.length];
        while (s >= 0 && s < tabel.length && !gezien[s] && o.size() < max && stappen++ < tabel.length) {
            gezien[s] = true;
            if (klein) { int van = s * mini; if (van + mini > ministroom.length) break; o.write(ministroom, van, mini); }
            else { int van = offset(s); if (van < 0 || van + grootte > d.length) break; o.write(d, van, grootte); }
            s = tabel[s];
        }
        byte[] b = o.toByteArray();
        return b.length > max ? java.util.Arrays.copyOf(b, (int) max) : b;
    }

    /** Het rood-zwarte mapboompje doorlopen (met grens tegen kringen) en elk item zijn pad geven. */
    private void boom(int i, String ouder, int diepte, boolean[] gezien) {
        if (i < 0 || i >= items.size() || gezien[i] || diepte > 64) return;
        gezien[i] = true;
        Item it = items.get(i);
        boom(it.links, ouder, diepte + 1, gezien);
        it.pad = ouder.isEmpty() ? it.naam : ouder + "/" + it.naam;
        paden.put(it.pad, it);
        if (it.soort == 1) boom(it.kind, it.pad, diepte + 1, gezien);
        boom(it.rechts, ouder, diepte + 1, gezien);
    }

    boolean heeft(String pad) { Item it = paden.get(pad); return it != null && it.soort == 2; }

    /** De inhoud van een stream (null als hij er niet is). */
    byte[] stroom(String pad) {
        Item it = paden.get(pad);
        if (it == null || it.soort != 2) return null;
        long g = Math.min(it.grootte, MAX_STREAM);
        if (g == 0) return new byte[0];
        return it.grootte < miniGrens ? keten(it.start, g, true) : keten(it.start, g, false);
    }

    /** Namen van de items direct onder een map ("" = de wortel). */
    List<String> onder(String map) {
        List<String> l = new ArrayList<>();
        for (Item it : items) if (it.pad != null && !it.pad.isEmpty()) {
            int k = it.pad.lastIndexOf('/');
            String ouder = k < 0 ? "" : it.pad.substring(0, k);
            if (ouder.equals(map)) l.add(it.naam);
        }
        return l;
    }
}
