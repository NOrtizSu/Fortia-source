# SPDX-License-Identifier: AGPL-3.0-or-later
"""v4: classifier photos from SNAPMe (Chin et al., USDA-ARS, CC BY-SA 4.0, DOI 10.15482/USDA.ADC/1528346).

SNAPMe has 1 475 "before eating" phone photos of US home meals, each linked to the lines of a food record
(FNDDS food description and grams), but no boxes. A photo is used when one line is the meal (the only line, or
>= 70 % of the recorded grams; a drink must be the only line, since a mug of coffee outweighs the plate next to
it) and that line's description maps to one of our classes (RULES below; anything ambiguous is left out). The
photo is stored with its short side at 320 px; participants are kept in one split (group = participant).

-> --out csv (path, class, source, source_id, url, author, licence, licence_url, kind, group) for
   build_dataset_v3.py --extra-csv.

usage: python snapme.py --root D:/FoodML/dl/snapme/x/snapme_db_09Dec2022 --work D:/FoodML --out D:/FoodML/snapme.csv
"""
import argparse
import os
import re

import pandas as pd
from PIL import Image, ImageOps

# FNDDS description (regex, case-insensitive, matched at the start) -> class; first match wins
RULES = [
    (r"apple, raw", "apple"), (r"banana, raw", "banana"), (r"orange, raw", "orange"),
    (r"tangerine|clementine|mandarin", "mandarin"), (r"grapes, raw", "grapes"), (r"grapefruit, raw", "grapefruit"),
    (r"strawberries, raw", "strawberry"), (r"raspberries, raw", "raspberries"), (r"blueberries, raw", "blueberries"),
    (r"blackberries, raw", "blackberries"), (r"cherries, (sweet|sour), raw", "cherries"), (r"pear(, japanese)?, raw", "pear"),
    (r"peach, raw", "peach"), (r"kiwi fruit, raw", "kiwi"), (r"watermelon, raw", "watermelon"),
    (r"(cantaloupe|honeydew|melon)", "melon"), (r"pineapple, raw", "pineapple"), (r"mango, raw", "mango"),
    (r"avocado, raw", "avocado"), (r"pomegranate, raw", "pomegranate"), (r"persimmon, raw", "persimmon"),
    (r"plum, raw", "plum"), (r"apricot, raw", "apricot"), (r"figs?, raw", "fig"), (r"dates?, ", "dates"),
    (r"raisins", "raisins"), (r"carrots?, raw", "carrot"), (r"celery, raw", "celery"),
    (r"cucumber, raw", "cucumber"), (r"tomatoes?, raw", "tomato"), (r"pepper, sweet, (green|red|yellow), raw", "bell_pepper"),
    (r"broccoli, cooked", "broccoli"), (r"cabbage, green, cooked", "cabbage"), (r"potato, boiled", "potato"),
    (r"potato, baked", "baked_potato"), (r"potato, mashed", "mashed_potatoes"), (r"french fries|potato, french fried", "french_fries"),
    (r"sweet potato", "sweet_potato"), (r"edamame", "edamame"), (r"soybean curd|tofu", "tofu"),
    (r"bread, french or vienna", "baguette"), (r"bread, (sour dough|white|italian)", "bread"),
    (r"bread, (whole wheat|wheat or cracked wheat|multigrain)", "wholemeal_bread"), (r"bagel", "bagel"),
    (r"croissant", "croissant"), (r"naan", "flatbread"), (r"pancakes", "pancakes"), (r"waffle", "waffles"),
    (r"french toast", "french_toast"), (r"oatmeal", "oatmeal"), (r"pasta, cooked", "pasta"),
    (r"macaroni or noodles with cheese", "mac_and_cheese"), (r"rice, white, cooked", "rice"),
    (r"rice, brown, cooked", "brown_rice"), (r"fried rice", "fried_rice"), (r"pad thai", "pad_thai"),
    (r"dumpling, steamed", "dumplings"), (r"soup, mostly noodles", "noodle_soup"),
    (r"chicken or turkey noodle soup", "chicken_soup"), (r"tomato soup", "tomato_soup"),
    (r"vegetable soup", "soup"), (r"lentil soup", "lentils"), (r"pizza", "pizza"),
    (r"egg, whole, fried", "fried_egg"), (r"egg, whole, boiled", "boiled_egg"), (r"guacamole", "guacamole"),
    (r"hummus", "hummus"), (r"salmon, (baked|broiled|grilled)", "salmon"), (r"lamb chop", "lamb"),
    (r"cheese, mozzarella", "mozzarella"), (r"cheese, cottage", "cottage_cheese"), (r"cheese, cream", "cream_cheese"),
    (r"yogurt", "yogurt"), (r"ice cream", "ice_cream"), (r"peanut butter$", "peanut_butter"),
    (r"(milk chocolate candy|chocolate, sweet or dark)", "chocolate"), (r"cookie, brownie", "brownie"),
    (r"cookie", "cookie"), (r"doughnut", "donut"), (r"muffin", "muffin"), (r"roll, sweet, cinnamon bun", "cinnamon_roll"),
    (r"tiramisu", "tiramisu"), (r"cheesecake", "cheesecake"), (r"popcorn", "popcorn"), (r"tortilla chips", "tortilla_chips"),
    (r"potato chips", "potato_chips"), (r"crackers", "crackers"), (r"almonds", "almonds"), (r"walnuts", "walnuts"),
    (r"pistachio", "pistachios"), (r"cashew", "cashews"), (r"peanuts", "peanuts"),
    # drinks: only as the only line of a photo
    (r"tea, hot, (leaf|herbal)", "tea"), (r"tea, iced", "iced_tea"), (r"coffee, espresso", "espresso"),
    (r"coffee, (cafe )?latte|coffee, cappuccino", "coffee_with_milk"), (r"iced coffee|coffee, iced latte", "iced_coffee"),
    (r"hot chocolate", "hot_chocolate"), (r"milk, (whole|reduced fat|low fat|nonfat|lactose free|nfs)|almond milk|soy milk", "milk"),
    (r"orange juice", "orange_juice"), (r"fruit (and vegetable )?smoothie", "smoothie"), (r"beer", "beer"),
    (r"wine, table, red", "red_wine"), (r"wine, table, white", "white_wine"), (r"water, (tap|bottled)|carbonated water", "water"),
]
DRINK = re.compile(r"^(tea|coffee|iced coffee|hot chocolate|milk|almond milk|soy milk|orange juice|fruit|beer|wine|water|"
                   r"carbonated)", re.I)


def map_class(desc, ids):
    for pat, cid in RULES:
        if re.match(pat, desc, re.I) and cid in ids:
            return cid
    return None


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--root", required=True)
    ap.add_argument("--work", default="D:/FoodML")
    ap.add_argument("--classes", default=os.path.join(os.path.dirname(os.path.abspath(__file__)), "classes_config.py"))
    ap.add_argument("--out", required=True)
    ap.add_argument("--share", type=float, default=0.7)
    a = ap.parse_args()
    import sys
    sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
    from classes_config import CLASSES
    ids = {c["id"] for c in CLASSES}
    cs = os.path.join(a.root, "snapme_cs_db")
    link = pd.read_csv(os.path.join(cs, "master_SNAPME_linkfile.csv"))
    before = set(os.listdir(os.path.join(cs, "before_photos")))
    link = link[link.filename.isin(before) & (link.packaged_food == 0)]
    g = link.groupby("filename")
    n, total = g.size(), g.FoodAmt.sum()
    top = link.loc[g.FoodAmt.idxmax()].set_index("filename")
    share = top.FoodAmt / total
    out_dir = os.path.join(a.work, "images", "snapme")
    os.makedirs(out_dir, exist_ok=True)
    rows, skipped = [], {}
    for fn, r in top.iterrows():
        single = n[fn] == 1
        if not (single or share[fn] >= a.share):
            skipped["several foods"] = skipped.get("several foods", 0) + 1
            continue
        desc = str(r.Food_Description)
        if DRINK.match(desc) and not single:
            skipped["drink next to food"] = skipped.get("drink next to food", 0) + 1
            continue
        cid = map_class(desc, ids)
        if cid is None:
            skipped["no class"] = skipped.get("no class", 0) + 1
            continue
        dst = os.path.join(out_dir, os.path.splitext(fn)[0] + ".jpg")
        if not os.path.exists(dst):
            try:
                im = ImageOps.exif_transpose(Image.open(os.path.join(cs, "before_photos", fn))).convert("RGB")
            except OSError:  # 15 photos are HEIF despite their .jpeg name: left out
                skipped["unreadable"] = skipped.get("unreadable", 0) + 1
                continue
            s = 320 / min(im.size)
            if s < 1:
                im = im.resize((round(im.size[0] * s), round(im.size[1] * s)), Image.BICUBIC)
            im.save(dst, "JPEG", quality=90)
        rows.append({"path": dst, "class": cid, "source": "snapme", "source_id": fn, "description": desc,
                     "url": "https://doi.org/10.15482/USDA.ADC/1528346",
                     "author": "SNAPMe study participants (Chin et al., USDA-ARS)", "licence": "CC BY-SA 4.0",
                     "licence_url": "https://creativecommons.org/licenses/by-sa/4.0/", "kind": "photo",
                     "group": "snapme" + str(r.subject_id)})
    d = pd.DataFrame(rows)
    d.to_csv(a.out, index=False)
    print(len(d), "photos;", skipped, flush=True)
    print(d["class"].value_counts().to_string())


if __name__ == "__main__":
    main()
