package nl.rene.tools;

import android.security.keystore.KeyGenParameterSpec;

import java.io.InputStream;
import java.io.OutputStream;
import java.security.Key;
import java.security.KeyStoreSpi;
import java.security.Provider;
import java.security.SecureRandom;
import java.security.Security;
import java.security.cert.Certificate;
import java.security.spec.AlgorithmParameterSpec;
import java.util.Collections;
import java.util.Date;
import java.util.Enumeration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.crypto.KeyGeneratorSpi;
import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;

/** De sleutelopslag van Android ("AndroidKeyStore"), in het geheugen: Robolectric heeft die niet. Alleen AES-sleutels. */
final class ProefSleutels extends Provider {
    static final Map<String, SecretKey> SLEUTELS = new ConcurrentHashMap<>();

    @SuppressWarnings("deprecation")
    private ProefSleutels() {
        super("AndroidKeyStore", 1.0, "proefsleutels");
        putService(new Dienst(this, "KeyStore", "AndroidKeyStore"));
        putService(new Dienst(this, "KeyGenerator", "AES"));
    }

    static void installeer() {
        Security.removeProvider("AndroidKeyStore");
        SLEUTELS.clear();
        Security.addProvider(new ProefSleutels());
    }

    /** Alle sleutels weg: zoals na verwijderen en opnieuw installeren, of op een andere telefoon. */
    static void leeg() { SLEUTELS.clear(); }

    static final class Dienst extends Provider.Service {
        Dienst(Provider p, String soort, String naam) { super(p, soort, naam, "nl.rene.tools." + soort, null, null); }
        @Override public Object newInstance(Object x) { return "KeyStore".equals(getType()) ? new Opslag() : new Maker(); }
    }

    static final class Maker extends KeyGeneratorSpi {
        private String naam;
        private int bits = 256;
        @Override protected void engineInit(SecureRandom r) { }
        @Override protected void engineInit(int n, SecureRandom r) { bits = n; }
        @Override protected void engineInit(AlgorithmParameterSpec s, SecureRandom r) {
            KeyGenParameterSpec k = (KeyGenParameterSpec) s;
            naam = k.getKeystoreAlias();
            if (k.getKeySize() > 0) bits = k.getKeySize();
        }
        @Override protected SecretKey engineGenerateKey() {
            byte[] b = new byte[bits / 8];
            new SecureRandom().nextBytes(b);
            SecretKey k = new SecretKeySpec(b, "AES");
            SLEUTELS.put(naam, k);
            return k;
        }
    }

    static final class Opslag extends KeyStoreSpi {
        @Override public Key engineGetKey(String a, char[] w) { return SLEUTELS.get(a); }
        @Override public java.security.KeyStore.Entry engineGetEntry(String a, java.security.KeyStore.ProtectionParameter p) {
            return SLEUTELS.containsKey(a) ? new java.security.KeyStore.SecretKeyEntry(SLEUTELS.get(a)) : null;
        }
        @Override public boolean engineContainsAlias(String a) { return SLEUTELS.containsKey(a); }
        @Override public void engineDeleteEntry(String a) { SLEUTELS.remove(a); }
        @Override public Enumeration<String> engineAliases() { return Collections.enumeration(SLEUTELS.keySet()); }
        @Override public int engineSize() { return SLEUTELS.size(); }
        @Override public boolean engineIsKeyEntry(String a) { return SLEUTELS.containsKey(a); }
        @Override public void engineLoad(InputStream in, char[] w) { }
        @Override public void engineStore(OutputStream o, char[] w) { }
        @Override public Date engineGetCreationDate(String a) { return SLEUTELS.containsKey(a) ? new Date(0) : null; }
        @Override public Certificate[] engineGetCertificateChain(String a) { return null; }
        @Override public Certificate engineGetCertificate(String a) { return null; }
        @Override public String engineGetCertificateAlias(Certificate x) { return null; }
        @Override public boolean engineIsCertificateEntry(String a) { return false; }
        @Override public void engineSetKeyEntry(String a, Key k, char[] w, Certificate[] x) { SLEUTELS.put(a, (SecretKey) k); }
        @Override public void engineSetKeyEntry(String a, byte[] k, Certificate[] x) { throw new UnsupportedOperationException(); }
        @Override public void engineSetCertificateEntry(String a, Certificate x) { throw new UnsupportedOperationException(); }
    }
}
