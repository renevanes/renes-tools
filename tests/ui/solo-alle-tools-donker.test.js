// Elke tool los starten, in donker: dezelfde controles als solo-alle-tools.test.js, apart zodat ze naast elkaar lopen.
process.env.SOLO_SCHEMA = 'dark';
require('./solo-alle-tools.test.js');
