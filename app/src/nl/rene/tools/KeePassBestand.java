package nl.rene.tools;

import java.io.DataInputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.function.BooleanSupplier;

/** De app en herstel gebruiken één vaste naam; er is geen leesbare vorm op schijf. */
final class KeePassBestand {
    static final String DIR = "keepass";
    static final String NAAM = "kluis.kdbx";
    static final String PAD = DIR + "/" + NAAM;
    static final int MAX = 8 * 1024 * 1024;
    private KeePassBestand() {}

    /** Snelle formaatcontrole van een al door het versleutelde archief gecontroleerd bestand, ook op Android 24/25. */
    static boolean herstelbaar(File f) {
        if (!f.isFile() || f.length() < 113 || f.length() > MAX) return false;
        try (DataInputStream in = new DataInputStream(new FileInputStream(f))) {
            if (in.readInt() != 0x03D9A29A) return false;
            int soort = in.readInt();
            if (soort == 0x65FB4BB5) { // KeePass 1 (.kdb): vlaggen, dan versie 3.x
                in.readInt();
                return (Integer.reverseBytes(in.readInt()) & 0xFFFFFF00) == 0x00030000;
            }
            if (soort != 0x67FB4BB5) return false;
            int versie = in.readInt() & 0xFEFFFFFF; // KDBX 3.0/3.1 en 4.0/4.1
            return versie == 0x00000400 || versie == 0x00000300;
        } catch (IOException e) { return false; }
    }

    /** Alleen vanaf Android 8 (of JVM) aangeroepen. Temp bevat uitsluitend KDBX, geen gedecodeerde waarden. */
    static boolean bewaar(File target, byte[] raw, BooleanSupplier geldig) throws IOException {
        File dir = target.getParentFile();
        if (dir == null || (!dir.isDirectory() && !dir.mkdirs())) throw new IOException();
        File tmp = File.createTempFile("keepass-", ".tmp", dir);
        try {
            try (FileOutputStream out = new FileOutputStream(tmp)) {
                out.write(raw);
                out.getFD().sync();
            }
            if (!geldig.getAsBoolean()) return false;
            Files.move(tmp.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } finally { tmp.delete(); }
    }
}
