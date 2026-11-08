# SPDX-License-Identifier: AGPL-3.0-or-later
"""v4: the Wikidata item of each class (its names in several languages and its Commons category), so that
fetch_wikimedia.py can also search Commons in those languages (full text) and by structured data ("depicts" =
P180 of the item). Wikidata content is CC0.

For every class: the item search (wbsearchentities) with its English and its Spanish name; the first hit whose
"instance of" / "subclass of" (P31 / P279) is a food or dish type, or whose description says so, is taken (a
QID given in --fixed wins). Written to --out (json: class -> qid, description, labels, commons category);
review it before using it (`print` shows one line per class).

Robot policy (https://wikitech.wikimedia.org/wiki/Robot_policy): one request at a time, under 5 per second,
descriptive User-Agent; answers are cached under --cache.

usage: python wikidata_dishes.py --classes celery,moussaka,... --out D:/FoodML/wm/wikidata.json
"""
import argparse
import hashlib
import json
import os
import re
import sys
import time

import requests

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from classes_config import CLASSES  # noqa: E402

API = "https://www.wikidata.org/w/api.php"
UA = "Fortia-food-model/1.0 (+https://github.com/NOrtizSu/Fortia-source) python-requests"
LANGS = ("en", "es", "ca", "gl", "eu", "fr", "it", "pt", "de", "el")
FOOD_TYPES = {"Q746549", "Q2095", "Q19861951", "Q1778821", "Q11004", "Q3314483", "Q25403900", "Q1756942",
              "Q1067519", "Q8195619", "Q1440397", "Q2920963", "Q178359", "Q182059", "Q40050", "Q13360264",
              "Q21032625", "Q2041543", "Q1621273", "Q18341307", "Q11002", "Q7802", "Q42527", "Q1757"}
FOOD_WORDS = re.compile(r"dish|food|soup|stew|dessert|pastry|cake|sweet|confection|bread|snack|sauce|drink|"
                        r"beverage|salad|vegetable|fruit|nut|cheese|sausage|meat|seafood|egg|plato|comida|"
                        r"cuisine|recipe|biscuit|cookie|pasta|rice|tapa", re.I)
session = requests.Session()
session.headers["User-Agent"] = UA
_last = [0.0]


def api(params, cache):
    params = dict(params, format="json", formatversion=2, maxlag=5)
    key = hashlib.sha1(json.dumps(params, sort_keys=True).encode()).hexdigest()
    path = os.path.join(cache, key + ".json")
    if os.path.exists(path):
        return json.load(open(path, encoding="utf-8"))
    for attempt in range(8):
        wait = 0.25 - (time.time() - _last[0])
        if wait > 0:
            time.sleep(wait)
        try:
            r = session.get(API, params=params, timeout=60)
        except requests.RequestException:
            r = None
        _last[0] = time.time()
        if r is not None and r.status_code == 200 and "error" not in r.json():
            os.makedirs(cache, exist_ok=True)
            json.dump(r.json(), open(path, "w", encoding="utf-8"))
            return r.json()
        time.sleep(min(120, 5 * 2 ** attempt))  # 429 / maxlag: back off
    raise RuntimeError(f"Wikidata API failed: {params}")


def is_food(ent):
    claims = ent.get("claims", {})
    ids = {c["mainsnak"].get("datavalue", {}).get("value", {}).get("id") for p in ("P31", "P279")
           for c in claims.get(p, [])}
    desc = ent.get("descriptions", {}).get("en", {}).get("value", "")
    return bool(ids & FOOD_TYPES) or bool(FOOD_WORDS.search(desc))


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--classes", required=True, help="comma-separated class ids (classes_config.py)")
    ap.add_argument("--fixed", default="", help="class=QID,... chosen by hand")
    ap.add_argument("--out", required=True)
    ap.add_argument("--cache", default="D:/FoodML/wm/wikidata_cache")
    a = ap.parse_args()
    conf = {c["id"]: c for c in CLASSES}
    fixed = dict(x.split("=") for x in a.fixed.split(",") if x)
    out = {}
    for cid in a.classes.split(","):
        c = conf[cid]
        qids = [fixed[cid]] if cid in fixed else []
        if not qids:
            for lang, name in (("en", c["en"]), ("es", c["es"].split("(")[0].split("/")[0].strip())):
                d = api({"action": "wbsearchentities", "search": name, "language": lang, "type": "item",
                         "limit": 7}, a.cache)
                qids += [h["id"] for h in d.get("search", []) if h["id"] not in qids]
        pick = None
        for i in range(0, len(qids), 50):
            d = api({"action": "wbgetentities", "ids": "|".join(qids[i:i + 50]), "props": "labels|descriptions|claims",
                     "languages": "|".join(LANGS)}, a.cache)
            ents = d.get("entities", {})
            for q in qids[i:i + 50]:
                if q in ents and (cid in fixed or is_food(ents[q])):
                    pick = ents[q]
                    break
            if pick:
                break
        if not pick:
            print(f"{cid}: no food item among {qids[:6]}", flush=True)
            continue
        cat = [x["mainsnak"].get("datavalue", {}).get("value") for x in pick.get("claims", {}).get("P373", [])]
        labels = {lang: v["value"] for lang, v in pick.get("labels", {}).items()}
        out[cid] = {"qid": pick["id"], "description": pick.get("descriptions", {}).get("en", {}).get("value", ""),
                    "labels": labels, "commons_category": cat[0] if cat else ""}
        print(f"{cid}: {pick['id']} {labels.get('en', '')!r} / {labels.get('es', '')!r} — "
              f"{out[cid]['description']} [{out[cid]['commons_category']}]", flush=True)
    json.dump(out, open(a.out, "w", encoding="utf-8"), ensure_ascii=False, indent=1)
    print(len(out), "classes ->", a.out)


if __name__ == "__main__":
    main()
