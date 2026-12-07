package nl.rene.tools;

/** Het facturendossier staat versleuteld op de telefoon en gaat apart (ontsleuteld in het versleutelde archief) mee in de backup. */
public class FacturenDossierOpslagTest {
    static void check(boolean value, String why) { if (!value) throw new AssertionError(why); }

    public static void main(String[] args) throws Exception {
        check("facturen/dossier.bin".equals(FacturenDossier.PAD), "versleuteld bestand in de map facturen");
        check(AppData.fileRule(FacturenDossier.PAD) != null, "het versleutelde dossier gaat niet als gewoon bestand mee (de sleutel blijft op de telefoon)");
        check(AppData.fileRule("facturen/dossier.bin.writing") != null, "ook niet half geschreven");
        check(AppData.fileRule("facturen/dossier.json") == null, "een oud, leesbaar dossier (van vóór de omzetting) gaat nog wel mee");
        check(AppData.fileRule("facturen/aanleveren.json") == null, "de rest van de map facturen gaat gewoon mee");
        check("fdossier".equals(AppData.target(AppData.FACTUREN_DOSSIER)), "het ontsleutelde dossier in het archief wordt herkend");
        check(AppData.FACTUREN_DOSSIER.startsWith(AppData.SECRET_DIR + "/"), "bij de geheimen van het archief");
        check(!ToolData.keepFile(FacturenDossier.PAD), "niet in de leesbare Toolgegevens");
        check(!AppData.restoreRoots(java.util.Arrays.asList("facturen"), null).isEmpty(), "de map facturen wordt nog steeds teruggezet");
        FacturenDossier.check("{}");
        FacturenDossier.check("{\"items\":{}}");
        try { FacturenDossier.check("{\"iets\":1}"); throw new AssertionError("geen dossier geaccepteerd"); } catch (Exception verwacht) { }
        System.out.println("FacturenDossierOpslagTest: ok");
    }
}
