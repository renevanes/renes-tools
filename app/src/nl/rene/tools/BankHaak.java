package nl.rene.tools;

/** Haken van Bankzaken in de basis ({@link ModuleHaak}). */
final class BankHaak extends ModuleHaak {
    @Override boolean websiteBezig() { return Bank.linking; }
}
