// Interface-patronen in donker: het tweede rondje van "hooguit één gevulde hoofdknop per scherm", met alle toestemmingen.
// Apart van ui-patronen-donker.test.js zodat het langste deel van de interfacetests korter wordt (18-12-2026).
// Doet mee met UI_ALLEEN=versie (het woord changelog), net als ui-patronen.test.js: dezelfde schermen, ook Versie en updates.
process.env.UIP_VARIANT = 'donker';
process.env.UIP_FASE = 'toestemmingen';
require('./ui-patronen.test.js');
