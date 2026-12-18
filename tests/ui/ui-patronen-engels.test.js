// Interface-patronen in het Engels (licht): dezelfde controles als ui-patronen.test.js, apart gedraaid zodat geen van de drie tegen
// de tijdslimiet van run-ui.sh loopt en ze naast elkaar lopen.
// Meet ook Versie en updates met het wijzigingslog (changelog), dus doet mee met UI_ALLEEN=versie, zoals ui-patronen.test.js.
process.env.UIP_VARIANT = 'engels';
require('./ui-patronen.test.js');
