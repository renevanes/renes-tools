"""Tests voor tools/logboek/herkenning.py, met verzonnen regels (nooit echte uit het logboek)."""
import importlib.util
import io
import os
import tempfile
import unittest
from contextlib import redirect_stdout

HIER = os.path.dirname(os.path.abspath(__file__))
spec = importlib.util.spec_from_file_location("herkenning", os.path.join(HIER, "..", "..", "tools", "logboek", "herkenning.py"))
herkenning = importlib.util.module_from_spec(spec)
spec.loader.exec_module(herkenning)


def melding(tijd, tekst, soort="FACTUURHERKEN"):
    return "%s [%s] v1.340 (400)\n%s\n\n" % (tijd, soort, tekst)


class HerkenningTest(unittest.TestCase):
    def setUp(self):
        self.map = tempfile.mkdtemp()
        tekst = (melding("2026-12-10 10:00:00", "nieuw: bron=mail soort=factuur score=9 tekst=ja nummer=label datum=sterk verval=- bedrag=te-betalen btw=btw redenen=woord-factuur,veld-nummer lev=L1a2b3c")
                 + melding("2026-12-10 10:00:01", "nieuw: bron=mail soort=factuur score=5 tekst=ja nummer=factuur datum=datum verval=label bedrag=totaal btw=- redenen=woord-factuur lev=L1a2b3c")
                 + melding("2026-12-10 10:00:02", "overgeslagen: bron=mail soort=geen score=-4 tekst=ja nummer=- datum=- verval=- bedrag=- btw=- redenen=niet-naam-voorwaarden lev=A9f8e7d")
                 + melding("2026-12-10 10:00:03", "nieuw: bron=website tekst=nee nummer=- datum=naam verval=- bedrag=- btw=- lev=Lffffff")
                 + melding("2026-12-10 11:00:00", "correctie: veld=nummer was=factuur nu=anders eerst=herkend geleerd=ja lev=L1a2b3c")
                 + melding("2026-12-10 11:00:01", "correctie: veld=btw was=- nu=ingevuld eerst=herkend geleerd=nee lev=L1a2b3c")
                 + melding("2026-12-10 12:00:00", "oordeel: wel factuur (zelf, was overgeslagen) score=-4 redenen=niet-naam-voorwaarden lev=A9f8e7d")
                 + melding("2026-12-10 12:00:01", "oordeel: geen factuur (zelf) bron=mail score=5 redenen=woord-factuur lev=L1a2b3c")
                 + melding("2026-12-10 12:00:02", "bijgewerkt: 4 van 5 bronnen", soort="NIEUWS"))
        with open(os.path.join(self.map, "2026-12-10T130000Z-ab12cd34.txt"), "w", encoding="utf-8") as f:
            f.write("Logboek Tools\n\n" + tekst)
        with open(os.path.join(self.map, "2026-12-10T140000Z-ab12cd34.txt"), "w", encoding="utf-8") as f:
            f.write("Logboek Tools\n\n" + melding("2026-12-10 10:00:00", "nieuw: bron=mail soort=factuur score=9 tekst=ja nummer=label datum=sterk verval=- bedrag=te-betalen btw=btw redenen=woord-factuur,veld-nummer lev=L1a2b3c"))

    def test_tellingen(self):
        r = herkenning.analyseer(self.map)
        self.assertEqual(r["documenten"], 4)  # dubbel verstuurd telt één keer, NIEUWS telt niet
        self.assertEqual(r["overgeslagen"], 1)
        self.assertEqual(r["zonderTekst"], 1)
        self.assertEqual(r["velden"]["nummer"]["gevonden"], 2)
        self.assertEqual(r["velden"]["nummer"]["regels"]["label"], 1)
        self.assertEqual(r["correcties"]["nummer"], {"factuur → anders": 1})
        self.assertEqual(r["geleerd"], 1)
        slecht = [b for b in r["perRegel"] if b["verbeterd"]]
        self.assertEqual(slecht[0]["veld"], "nummer")
        self.assertEqual(slecht[0]["regel"], "factuur")
        self.assertEqual(r["oordelen"]["welFactuurOvergeslagen"], 1)
        self.assertEqual(r["oordelen"]["redenenBijWelFactuur"], {"niet-naam-voorwaarden": 1})
        self.assertEqual(r["oordelen"]["geenFactuurBewaard"], 1)
        self.assertEqual(r["leveranciers"][0]["lev"], "L1a2b3c")

    def test_sinds_en_markdown(self):
        r = herkenning.analyseer(self.map, "2026-12-10T135000Z")
        self.assertEqual(r["documenten"], 1)
        out = io.StringIO()
        with redirect_stdout(out):
            herkenning.main([self.map])
        tekst = out.getvalue()
        self.assertIn("## Factuurherkenning", tekst)
        self.assertIn("nummer via factuur: 1 van 1 verbeterd", tekst)


if __name__ == "__main__":
    unittest.main()
