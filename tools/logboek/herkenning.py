#!/usr/bin/env python3
"""Hoe goed herkent Tools facturen? Analyse van de regels FACTUURHERKEN in het foutlogboek (map logboek/ van Rene's privé
statistiekrepository; zie FacturenLeren.java en AGENTS.md, "Factuurherkenning verbeteren").

De regels bevatten alleen vaste woorden, aantallen en een gehashte leverancier (nooit bedragen, nummers, namen of tekst):

  nieuw: bron=mail soort=factuur score=7 tekst=ja nummer=label datum=sterk verval=- bedrag=te-betalen btw=btw redenen=... lev=L1a2b3c
  overgeslagen: bron=mail soort=geen score=-3 ... lev=A9f8e7d
  correctie: veld=nummer was=factuur nu=anders eerst=herkend geleerd=ja lev=L1a2b3c
  oordeel: geen factuur (zelf) bron=mail score=7 redenen=... lev=L1a2b3c
  oordeel: wel factuur (zelf, was overgeslagen) score=1 redenen=... lev=A9f8e7d

  python3 tools/logboek/herkenning.py <map logboek/> [--sinds 2026-12-10] [--json]

Wat het laat zien: per veld hoe vaak het gevonden werd en met welke regel; per regel hoe vaak Rene de waarde verbeterde
(dat is de regel om te verbeteren); welke redenen vaak bij een verkeerd oordeel (factuur of niet) horen; en leveranciers
waar veel ontbreekt. Alles hierin mag in een openbaar issue (geen gegevens), maar het logboek zelf blijft privé.
"""
import argparse
import importlib.util
import json
import os
import re
import sys
from collections import Counter, defaultdict

HIER = os.path.dirname(os.path.abspath(__file__))
_spec = importlib.util.spec_from_file_location("analyse", os.path.join(HIER, "analyse.py"))
analyse = importlib.util.module_from_spec(_spec)
_spec.loader.exec_module(analyse)

SOORT = "FACTUURHERKEN"
VELDEN = ["nummer", "datum", "verval", "bedrag", "btw"]
SLEUTEL = re.compile(r"(\w+)=([^\s]+)")
SOORT_OK = re.compile(r"^[A-Za-z0-9,?\-]{0,400}$")


def regels(map_, sinds=""):
    """Alle FACTUURHERKEN-regels (één keer, ook als een bestand dubbel verstuurd werd), oudste eerst."""
    uit, gezien = [], set()
    for b in sorted(f for f in os.listdir(map_) if analyse.BESTAND.match(f)):
        r = analyse.lees_bestand(os.path.join(map_, b))
        if not r:
            continue
        for x in r[1]:
            if x["soort"] != SOORT or (sinds and x["bestandTijd"] < sinds):
                continue
            for regel in x["tekst"].split("\n"):
                k = (x["installatie"], x["tijd"], regel)
                if k in gezien or not regel.strip():
                    continue
                gezien.add(k)
                uit.append({"tijd": x["tijd"], "versie": x["versie"], "regel": regel.strip()})
    uit.sort(key=lambda y: y["tijd"])
    return uit


def ontleed(regel):
    """("nieuw", {bron: mail, ...}) of (None, {}) voor een regel die hier niet bij hoort."""
    m = re.match(r"^(nieuw|opnieuw|overgeslagen|correctie|oordeel|opnieuw gelezen na leren)\b", regel)
    if not m:
        return None, {}
    soort = m.group(1)
    velden = {k: v for k, v in SLEUTEL.findall(regel) if SOORT_OK.match(v)}
    if soort == "oordeel":
        velden["oordeel"] = "geen" if "geen factuur" in regel else "wel"
    return soort, velden


def analyseer(map_, sinds=""):
    docs, correcties, oordelen = [], [], []
    for x in regels(map_, sinds):
        soort, v = ontleed(x["regel"])
        if soort in ("nieuw", "opnieuw", "overgeslagen"):
            v["wanneer"] = soort
            docs.append(v)
        elif soort == "correctie":
            correcties.append(v)
        elif soort == "oordeel":
            oordelen.append(v)
    r = {"documenten": len(docs), "nieuw": sum(1 for d in docs if d["wanneer"] == "nieuw"),
         "opnieuw": sum(1 for d in docs if d["wanneer"] == "opnieuw"), "overgeslagen": sum(1 for d in docs if d["wanneer"] == "overgeslagen"),
         "zonderTekst": sum(1 for d in docs if d.get("tekst") == "nee")}
    # Per veld: gevonden (en met welke regel) of niet
    per_veld = {}
    for veld in VELDEN:
        tel = Counter(d.get(veld, "-") for d in docs if d["wanneer"] != "overgeslagen")
        totaal = sum(tel.values())
        mis = tel.get("-", 0)
        per_veld[veld] = {"gevonden": totaal - mis, "ontbreekt": mis, "pct": round(100.0 * (totaal - mis) / totaal, 1) if totaal else 0.0,
                          "regels": dict(tel.most_common())}
    r["velden"] = per_veld
    # Correcties per veld en per regel die de verkeerde waarde gaf: hoe vaak zat welke regel ernaast
    corr = defaultdict(lambda: Counter())
    for c in correcties:
        corr[c.get("veld", "?")][c.get("was", "?") + " → " + c.get("nu", "?")] += 1
    r["correcties"] = {k: dict(v.most_common()) for k, v in corr.items()}
    r["geleerd"] = sum(1 for c in correcties if c.get("geleerd") == "ja")
    r["nietGeleerd"] = sum(1 for c in correcties if c.get("geleerd") == "nee")
    # Betrouwbaarheid per regel: gevonden met die regel tegenover hoe vaak die waarde verbeterd werd
    fout = Counter()
    for c in correcties:
        if c.get("nu") in ("anders", "leeg") and c.get("was") not in ("-", "?"):
            fout[(c.get("veld"), c.get("was"))] += 1
    betrouw = []
    for veld in VELDEN:
        for regel, n in per_veld[veld]["regels"].items():
            if regel == "-":
                continue
            f = fout.get((veld if veld != "verval" else "verval", regel), 0)
            betrouw.append({"veld": veld, "regel": regel, "gevonden": n, "verbeterd": f, "pctVerbeterd": round(100.0 * f / n, 1) if n else 0.0})
    betrouw.sort(key=lambda b: (-b["pctVerbeterd"], -b["verbeterd"]))
    r["perRegel"] = betrouw
    # Soort: verdeling, en welke redenen bij een verkeerd oordeel hoorden
    r["soort"] = dict(Counter(d.get("soort", "-") for d in docs if d.get("soort")).most_common())
    r["scores"] = dict(sorted(Counter(int(d["score"]) for d in docs if re.match(r"^-?\d+$", d.get("score", ""))).items()))
    fp = [o for o in oordelen if o["oordeel"] == "geen"]  # bewaard, maar geen factuur
    fn = [o for o in oordelen if o["oordeel"] == "wel"]   # overgeslagen, maar wel een factuur
    def redenen(lijst):
        c = Counter()
        for o in lijst:
            for x in o.get("redenen", "").split(","):
                if x and x != "-":
                    c[x] += 1
        return dict(c.most_common(15))
    r["oordelen"] = {"geenFactuurBewaard": len(fp), "welFactuurOvergeslagen": len(fn),
                     "redenenBijGeenFactuur": redenen(fp), "redenenBijWelFactuur": redenen(fn),
                     "scoresBijGeenFactuur": dict(Counter(o.get("score", "-") for o in fp).most_common()),
                     "scoresBijWelFactuur": dict(Counter(o.get("score", "-") for o in fn).most_common())}
    # Leveranciers (gehasht) waar het vaakst iets ontbreekt
    per_lev = defaultdict(lambda: {"documenten": 0, "ontbreekt": Counter(), "correcties": 0})
    for d in docs:
        if d["wanneer"] == "overgeslagen":
            continue
        p = per_lev[d.get("lev", "-")]
        p["documenten"] += 1
        for veld in VELDEN:
            if d.get(veld, "-") == "-":
                p["ontbreekt"][veld] += 1
    for c in correcties:
        per_lev[c.get("lev", "-")]["correcties"] += 1
    lev = [{"lev": k, "documenten": v["documenten"], "correcties": v["correcties"], "ontbreekt": dict(v["ontbreekt"])} for k, v in per_lev.items()]
    lev.sort(key=lambda x: (-(x["correcties"] + sum(x["ontbreekt"].values())), x["lev"]))
    r["leveranciers"] = lev[:15]
    return r


def markdown(r):
    u = ["## Factuurherkenning", "",
         "%d documenten (%d nieuw, %d opnieuw gelezen, %d overgeslagen als geen factuur); %d zonder tekst uit de PDF." % (
             r["documenten"], r["nieuw"], r["opnieuw"], r["overgeslagen"], r["zonderTekst"]), "",
         "| Veld | Gevonden | Ontbreekt | Regels |", "|---|---|---|---|"]
    for veld, v in r["velden"].items():
        u.append("| %s | %d (%.1f%%) | %d | %s |" % (veld, v["gevonden"], v["pct"], v["ontbreekt"], ", ".join("%s %d" % kv for kv in v["regels"].items() if kv[0] != "-")))
    u += ["", "**Verbeterd door Rene** (veld: regel → wat hij deed): %d keer iets geleerd, %d keer niet." % (r["geleerd"], r["nietGeleerd"])]
    for veld, c in sorted(r["correcties"].items()):
        u.append("- %s: %s" % (veld, ", ".join("%s %d" % kv for kv in c.items())))
    slecht = [b for b in r["perRegel"] if b["verbeterd"]]
    if slecht:
        u += ["", "**Regels die vaak verbeterd worden** (eerst aanpakken):"]
        for b in slecht[:10]:
            u.append("- %s via %s: %d van %d verbeterd (%.1f%%)" % (b["veld"], b["regel"], b["verbeterd"], b["gevonden"], b["pctVerbeterd"]))
    o = r["oordelen"]
    u += ["", "**Factuur of niet**: %s; scores %s." % (", ".join("%s %d" % kv for kv in r["soort"].items()) or "-", ", ".join("%s:%d" % kv for kv in r["scores"].items()) or "-"),
          "- Bewaard maar geen factuur (Rene): %d; redenen %s" % (o["geenFactuurBewaard"], ", ".join("%s %d" % kv for kv in o["redenenBijGeenFactuur"].items()) or "-"),
          "- Overgeslagen maar wel een factuur (Rene): %d; redenen %s" % (o["welFactuurOvergeslagen"], ", ".join("%s %d" % kv for kv in o["redenenBijWelFactuur"].items()) or "-")]
    if r["leveranciers"]:
        u += ["", "| Leverancier (gehasht) | Documenten | Verbeterd | Ontbreekt |", "|---|---|---|---|"]
        for l in r["leveranciers"]:
            u.append("| %s | %d | %d | %s |" % (l["lev"], l["documenten"], l["correcties"], ", ".join("%s %d" % kv for kv in l["ontbreekt"].items()) or "-"))
    return "\n".join(u) + "\n"


def main(argv=None):
    a = argparse.ArgumentParser(description="Hoe goed herkent Tools facturen (regels FACTUURHERKEN in logboek/)")
    a.add_argument("map")
    a.add_argument("--sinds", default="", help="tijd uit de bestandsnaam (UTC) of een datum, bijv. 2026-12-10")
    a.add_argument("--json", action="store_true")
    x = a.parse_args(argv)
    if x.sinds and not analyse.SINDS_OK.match(x.sinds):
        a.error("--sinds als 2026-12-10 of 2026-12-10T101500Z")
    if not os.path.isdir(x.map):
        a.error("geen map: " + x.map)
    r = analyseer(x.map, x.sinds)
    sys.stdout.write(json.dumps(r, ensure_ascii=False, indent=1) + "\n" if x.json else markdown(r))


if __name__ == "__main__":
    main()
