package nl.rene.tools;

/** Haken van Reisverzoek ondertekenen in de basis ({@link ModuleHaak}). */
final class ReisHaak extends ModuleHaak {
    /** Een ID-kopie voor een open reisverzoek mag daar als bijlage mee (alleen voor het verzoek dat nu open is). */
    @Override java.util.function.Consumer<String> idKopieKomt() {
        final long gen = ReisVerzoek.generatie();
        return naam -> ReisVerzoek.gemaakt(naam, gen);
    }
}
