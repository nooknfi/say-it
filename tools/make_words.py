#!/usr/bin/env python3
"""Builds app/src/main/assets/words from the SymSpell frequency dictionaries.

Usage: git clone --depth 1 https://github.com/wolfgarbe/SymSpell && tools/make_words.py SymSpell
"""
import pathlib, sys

src = pathlib.Path(sys.argv[1])
out = pathlib.Path(__file__).resolve().parent.parent / "app/src/main/assets/words"
SOURCES = {
    "en": ["SymSpell.FrequencyDictionary/en-80k.txt", "SymSpell/frequency_dictionary_en_82_765.txt"],
    "es": ["SymSpell.FrequencyDictionary/es-100l.txt"], "fr": ["SymSpell.FrequencyDictionary/fr-100k.txt"],
    "de": ["SymSpell.FrequencyDictionary/de-100k.txt"], "it": ["SymSpell.FrequencyDictionary/it-100k.txt"],
    "ru": ["SymSpell.FrequencyDictionary/ru-100k.txt"],
}
# Everyday words that book-based lists miss.
EXTRA = {
    "en": """selfie selfies emoji emojis lol omg covid uber lyft grandkids doordash venmo would've could've should've xbox
        unfriend hashtag hashtags carwash meds haha aww colour favourite y'all wifi okay ok app apps podcast barista texted
        texting google googled youtube facebook instagram tiktok iphone ipad android netflix burrito burritos taco tacos
        gonna wanna gotta kinda sorta yeah yep nope nah hey wow oops ugh hmm email emails online website blog cannot
        babysitter daycare smartphone laptop password login username checkup veggies vegan gluten latte smoothie""",
    "es": """ok wifi email abuelita abuelito chévere taquería facebook google internet celular whatsapp app selfie
        carro troca parquear mami papi mijo mija platicar chamba""",
    "fr": "ok wifi email mail week end weekend google facebook internet selfie texto aujourd'hui bisous métro",
    "de": "ok okay wlan handy email internet google facebook selfie krankenhaus frühstück geburtstag bahnhof straße flughafen",
    "it": "ok wifi email google facebook internet selfie cellulare buongiorno buonasera buonanotte",
    "ru": "ок окей вайфай интернет гугл смс селфи",
}
out.mkdir(parents=True, exist_ok=True)
for lang, files in SOURCES.items():
    freq = {}
    for f in files:
        for line in (src / f).read_text("utf-8-sig").splitlines():
            parts = line.split()
            if len(parts) != 2:
                continue
            w = parts[0].lower().replace("’", "'")
            if lang == "ru":
                w = w.replace("ё", "е")
            freq[w] = max(freq.get(w, 0), int(parts[1]))
    # As common as roughly the 3,000th word.
    usual = sorted(freq.values(), reverse=True)[3000]
    for w in EXTRA[lang].split():
        freq[w] = max(freq.get(w, 0), usual)
    words = sorted(freq, key=lambda w: (-freq[w], w))
    (out / f"{lang}.txt").write_text("\n".join(words) + "\n", "utf-8")
    print(lang, len(words))
