#!/usr/bin/env python3
"""Maakt AiLijst.java uit de gedeelde lijst met AI-modellen (kern/ai-modellen.json), voor LocalAi.

Gebruik: python3 tools/ai-lijst.py <uitvoer.java>   (build.sh, build-play.sh en tests/cloudsessie/java-bouwen.sh)
Welk bestand bij een model hoort staat zo op één plek voor alle apps; een lijst die niet klopt, stopt de bouw.
"""
import json
import os
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
sys.path.insert(0, os.path.join(ROOT, 'kern', 'hulp'))
import ai_modellen  # noqa: E402


def java(lijst):
    velden = ('sleutel', 'repo', 'commit', 'bestand', 'grootte', 'sha256', 'vervangt')
    regels = ',\n'.join('            {' + ', '.join(json.dumps(str(m.get(v, ''))) for v in velden) + '}' for m in lijst)
    return f'''package nl.rene.tools;

/** Gemaakt door tools/ai-lijst.py uit kern/ai-modellen.json; niet met de hand bewerken. */
final class AiLijst {{
    private AiLijst() {{ }}

    /** Per model: sleutel, repository, commit, bestand, grootte, SHA-256 en de sleutel van het model dat het vervangt (of leeg). */
    static final String[][] ALLE = {{
{regels}
    }};

    static String[] van(String sleutel) {{
        for (String[] m : ALLE) if (m[0].equals(sleutel)) return m;
        throw new IllegalArgumentException("Onbekend AI-model: " + sleutel);
    }}
}}
'''


if __name__ == '__main__':
    if len(sys.argv) != 2:
        raise SystemExit('gebruik: ai-lijst.py <uitvoer.java>')
    with open(sys.argv[1], 'w', encoding='utf-8') as f:
        f.write(java(ai_modellen.laad()))
