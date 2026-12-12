#!/usr/bin/env python3
"""Vérifie les fichiers de langue : JSON valide, mêmes clés que l'anglais, mêmes {paramètres},
et toutes les clés employées dans le code présentes en anglais.

Les textes de la barre (ev.<id>.bar, bg.<id>.bar, hud.*.bar) ne sont exigés que pour les langues à alphabet latin
(ou le russe, translittéré) : les autres envoient l'anglais à la barre.
"""
import json
import pathlib
import re
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
I18N = ROOT / "app/src/main/assets/i18n"
CODE = ROOT / "app/src/main/java"
LANGS = ["en", "zh", "hi", "es", "fr", "ar", "bn", "pt", "ru", "ur", "id", "de", "ja", "mr", "te", "tr", "ta", "vi", "ko", "it"]
BAR_LANGS = {"en", "es", "fr", "pt", "ru", "id", "de", "tr", "vi", "it"}
PARAM = re.compile(r"\{([a-z]+)\}")

errors = []
en = json.loads((I18N / "en.json").read_text(encoding="utf-8"))

# Clés employées dans le code (les clés dynamiques des onglets et des messages sont ajoutées).
used = set()
for f in CODE.rglob("*.kt"):
    used |= set(re.findall(r'\b(?:t|I18n\.bar|I18n\.t)\("([a-zA-Z0-9_.]+)"', f.read_text(encoding="utf-8")))
    used |= set(re.findall(r'Tab\("([a-z.]+)"', f.read_text(encoding="utf-8")))
events = re.findall(r'EventDef\("([a-z]+)"', (CODE / "com/canett/soundbar/events/Events.kt").read_text(encoding="utf-8"))
for e in events:
    used |= {f"ev.{e}", f"ev.{e}.bar"}
# Noms des fonds animés : « none » plus chaque Backdrop("id", …), envoyés aussi à la barre.
backdrops = re.findall(r'Backdrop\("([a-z]+)"', (CODE / "com/canett/soundbar/backdrops/Backdrops.kt").read_text(encoding="utf-8"))
for b in ["none"] + backdrops:
    used |= {f"bg.{b}", f"bg.{b}.bar"}
for k in sorted(used - set(en)):
    errors.append(f"en: clé employée dans le code mais absente : {k}")
for k in sorted(set(en) - used):
    errors.append(f"en: clé inutilisée : {k}")

for lang in LANGS:
    path = I18N / f"{lang}.json"
    if not path.exists():
        errors.append(f"{lang}: fichier absent")
        continue
    raw = path.read_text(encoding="utf-8")
    try:
        data = json.loads(raw)
    except json.JSONDecodeError as e:
        errors.append(f"{lang}: JSON invalide : {e}")
        continue
    need = {k for k in en if lang in BAR_LANGS or not k.endswith(".bar")}
    for k in sorted(need - set(data)):
        errors.append(f"{lang}: clé manquante : {k}")
    for k in sorted(set(data) - set(en)):
        errors.append(f"{lang}: clé inconnue : {k}")
    for k, v in data.items():
        if k in en and sorted(PARAM.findall(v)) != sorted(PARAM.findall(en[k])):
            errors.append(f"{lang}: {k} : paramètres {PARAM.findall(v)} au lieu de {PARAM.findall(en[k])}")
        if not v.strip():
            errors.append(f"{lang}: {k} : texte vide")
        if "�" in v:
            errors.append(f"{lang}: {k} : caractère de remplacement")

if errors:
    print("\n".join(errors))
    sys.exit(1)
print(f"{len(LANGS)} langues, {len(en)} clés : tout est en ordre.")
