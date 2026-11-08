# SPDX-License-Identifier: AGPL-3.0-or-later
"""Collect freely licensed food photos from Wikimedia Commons categories.

For every class in classes_config.py with `wikimedia` categories, walks each category (and its
subcategories down to the configured depth, skipping subcategories whose names look like non-food:
restaurants, shops, signs, art...), asks the API for image info + licence metadata, keeps only files
whose machine-readable licence is CC0, public domain, CC BY or CC BY-SA, downloads a ~500 px thumbnail
and stores it resized (short side 320 px, JPEG q90).

Etiquette (https://www.mediawiki.org/wiki/API:Etiquette): descriptive User-Agent, API requests in
series with maxlag=5, thumbnails from a standard width, few parallel downloads, back off on 429/503.
API responses are cached under <work>/wm/cache so reruns don't hit the API again.

Two phases: --plan (API only: <work>/wm/candidates.jsonl, how many free photos each class has) and
--download (thumbnails); both by default.

Output: <work>/wm/manifest.jsonl (one line per kept file: class, title, page, author, licence...)
        <work>/images/wm/<sha1>.jpg

usage: python fetch_wikimedia.py --work D:/FoodML [--plan | --download] [--threads 2]
"""
import argparse
import concurrent.futures as cf
import hashlib
import html
import io
import json
import os
import re
import sys
import threading
import time
from urllib.parse import urlencode

import requests
from PIL import Image, ImageOps

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from classes_config import CLASSES  # noqa: E402

API = "https://commons.wikimedia.org/w/api.php"
UA = "Fortia-food-model/1.0 (+https://github.com/NOrtizSu/Fortia-source) python-requests"
API_GAP = 0.25        # robot policy: one API request at a time, under 5 per second
MAX_DOWNLOADS = 2     # robot policy: at most 2 parallel media downloads (500 px thumbnails: far under 25 Mbps)
THUMB_WIDTH = 500  # a standard Commons thumbnail step
SHORT_SIDE = 320
LICENCE_OK = re.compile(r"^(cc0|pd|public domain|cc[- ]by(-sa)?[- ]\d|cc[- ]by(-sa)?$)", re.I)
SUBCAT_SKIP = re.compile(
    r"restaurant|shop|store|market|stall|sign|menu|logo|advert|poster|packag|label|brand|festival|"
    r"museum|statue|sculpture|painting|drawing|illustration|art\b|artwork|stamp|postcard|cookbook|"
    r"recipe book|book|video|audio|sound|map|people|chef|cook\b|cooks\b|eating|contest|competition|"
    r"factory|industry|production|plantation|field|tree|trees|flower|blossom|plant\b|plants\b|seed|"
    r"cultivar|farm|harvest|machine|equipment|utensil|tool|ingredient|by country|in art|history|"
    r"wikipedia|wiki loves|quality images|featured|valued|svg|diagram|text|toy|replica|fake|model",
    re.I)

session = requests.Session()
session.headers["User-Agent"] = UA
api_lock = threading.Lock()
_last_api = [0.0]


def api(params, cache_dir):
    params = dict(params, format="json", formatversion=2, maxlag=5)
    key = hashlib.sha1(json.dumps(params, sort_keys=True).encode()).hexdigest()
    path = os.path.join(cache_dir, key[:2], key + ".json")
    if os.path.exists(path):
        with open(path, "rb") as f:
            return json.loads(f.read())
    for attempt in range(8):
        with api_lock:
            wait = API_GAP - (time.time() - _last_api[0])
            if wait > 0:
                time.sleep(wait)
            try:  # reads as GET (cacheable by Wikimedia); POST only when 50 long titles would make the URL too long
                if len(urlencode(params)) < 6000:
                    r = session.get(API, params=params, timeout=60)
                else:
                    r = session.post(API, data=params, timeout=60)
            except requests.RequestException:
                r = None
            _last_api[0] = time.time()
        if r is not None and r.status_code == 200:
            data = r.json()
            if data.get("error", {}).get("code") == "maxlag":
                time.sleep(5 * (attempt + 1))
                continue
            os.makedirs(os.path.dirname(path), exist_ok=True)
            with open(path + ".tmp", "wb") as f:
                f.write(json.dumps(data).encode())
            os.replace(path + ".tmp", path)
            return data
        print("API retry", attempt, getattr(r, "status_code", None), file=sys.stderr, flush=True)
        time.sleep(min(60, 3 * 2 ** attempt))
    raise RuntimeError(f"API failed: {params}")


# for single foods (rank 1-2), dish subcategories mostly show other dishes that merely contain the food
INGREDIENT_SUBCAT_SKIP = re.compile(r"dish|soup|salad|cuisine|recipe|cake|pie|sauce|jam|juice|drink", re.I)


def category_files(cat, depth, cache_dir, seen_cats, found, level=0, ingredient=False):
    """Adds to `found` (title -> shallowest level) the files of a category and its subcategories to `depth`."""
    subcats = []
    cont = {}
    while True:
        d = api({"action": "query", "list": "categorymembers", "cmtitle": cat, "cmtype": "file|subcat",
                 "cmlimit": 500, **cont}, cache_dir)
        for m in d.get("query", {}).get("categorymembers", []):
            if m["ns"] == 6:
                found[m["title"]] = min(level, found.get(m["title"], level))
            elif m["ns"] == 14:
                subcats.append(m["title"])
        if "continue" not in d:
            break
        cont = d["continue"]
    if depth > 0:
        for sc in subcats:
            name = sc.split(":", 1)[1]
            if sc in seen_cats or SUBCAT_SKIP.search(name) or (ingredient and INGREDIENT_SUBCAT_SKIP.search(name)):
                continue
            seen_cats.add(sc)
            category_files(sc, depth - 1, cache_dir, seen_cats, found, level + 1, ingredient)


def search_files(term, cache_dir, found, level=1, limit=1500, mode="title", via=None):
    """v3: adds to `found` the photos whose file name contains `term` (Commons search, `intitle:` + bitmap only),
    for dishes whose categories hold few photos (many photos are uncategorised or filed under a restaurant).
    v4: mode "text" = the Commons full-text search (file name, description, categories: many photos imported from
    Flickr were never put in the dish's category); mode "depicts" = the files whose structured data says they
    depict the Wikidata item `term` (haswbstatement:P180=Q...). `via` records how each file was found."""
    query = {"title": f'intitle:"{term}"', "text": f'"{term}"', "depicts": f"haswbstatement:P180={term}"}[mode]
    cont = {}
    n = 0
    while n < limit:
        d = api({"action": "query", "list": "search", "srnamespace": 6, "srlimit": 500, "srwhat": "text",
                 "srsearch": f"{query} filetype:bitmap", **cont}, cache_dir)
        hits = d.get("query", {}).get("search", [])
        for m in hits:
            found[m["title"]] = min(level, found.get(m["title"], level))
            if via is not None:
                via.setdefault(m["title"], mode)
        n += len(hits)
        if "continue" not in d or not hits:
            break
        cont = d["continue"]


def strip_html(s):
    s = re.sub(r"<[^>]+>", "", s or "")
    return re.sub(r"\s+", " ", html.unescape(s)).strip()


# 1.9.1: who to credit when a file's machine-readable Artist is empty. A wrong name is worse than none (the row
# keeps the file's page), so every rule needs evidence and anything doubtful is left empty.
OWN_WORK = re.compile(
    r"^(own work|own photo\w*|my own (work|photo\w*|picture)|self[- ]made|selbst fotografiert|eigenes werk|"
    r"eigene arbeit|travail personnel|œuvre personnelle|trabajo propio|obra propia|opera propria|lavoro proprio|"
    r"obra pr[oò]pia|trabalho pr[oó]prio|eigen werk|praca w[łl]asna|w[łl]asna praca|собственная работа|"
    r"власна робота|kendi [çc]al[ıi][şs]mam|vlastn[ií] d[ií]lo|oma ty[öo]|eget arbejde|eget verk|eget arbete|"
    r"自己作品|自作|본인 저작물)\b", re.I)
NO_VALUE = {"", "n/a", "na", "-", "?", "none", "unknown", "anonymous", "unknown author", "see below", "see above"}
ZERO_WIDTH = re.compile("[\\u200b-\\u200f\\u202a-\\u202e\\u2060-\\u2064\\ufeff]")
BOT = re.compile(r"bot\b|^flickreviewr$|^commonsdelinker$|^commonshelper", re.I)   # BetacommandBot, Zwobot
NOT_A_NAME = re.compile(
    r"https?://|www\.|\.(com|org|net|gov|edu)\b|^(\w+:)?(image|file|bild|fichier|archivo|plik):|"
    r"\b(taken from|wikipedia|wikimedia|transferred|flickr|source|scan(ned)?|photo taken|own work|"
    r"this (file|image|photo)|released|contributed|courtesy|gfdl|cc-by|creative commons|licen[cs]e|"
    r"public domain|canon|nikon|olympus|sony|camera)\b", re.I)
USER_NS = (r"(?:user|benutzer|utilisateur|utente|usuario|usu[aá]rio|gebruiker|u[żz]ytkownik|участник|"
           r"kullan[ıi]c[ıi]|wikipedysta|uživatel)")


def clean_name(s):
    """Wiki or HTML markup -> the plain name; "" when what is left is not a name (a URL, a file, a sentence, a bot,
    "own work")."""
    s = ZERO_WIDTH.sub("", html.unescape(s or ""))
    s = re.sub(r"<[^>]+>", "", s)
    s = re.sub(r"\{\{\s*creator:([^|}]+)[^}]*\}\}", r"\1", s, flags=re.I)
    s = re.sub(r"\[\[(?:[^|\]]*:)?([^|\]:]+)\|([^\]]+)\]\]", r"\2", s)       # [[User:X|Label]] -> Label
    s = re.sub(r"\[\[(?:[^\]]*:)?([^\]:]+)\]\]", r"\1", s)                     # [[:en:User:X]] -> X
    s = re.sub(r"\[https?://\S+\s+([^\]]+)\]", r"\1", s)                     # [url Label] -> Label
    s = re.sub(r"\{\{[^{}]*\}\}", "", s)
    s = re.sub(r"'{2,}", "", s)
    s = re.sub(r"\s+", " ", s).strip(" .,;:-–—")
    s = re.sub(r"^(?:me|myself|i)\s*[,:]\s*", "", s, flags=re.I)
    s = re.sub(r"^(?:me|myself|i)\s*\((.+)\)$", r"\1", s, flags=re.I)          # "myself (Name)" -> Name
    s = re.sub(r"\s*\d{1,2}:\d{2}, .*$", "", s)                                # a signature's time stamp
    s = re.sub(r"\s*\((?:photographer|author|fotograf\w*|uploader|talk|discussion|diskussion)\)$", "", s, flags=re.I)
    s = re.sub(r"\s*\([^()]*\d{4}[^()]*\)$|[\s,]+\d{4}$", "", s)               # "(2004-09-19)", " 2004"
    if s.count("(") > s.count(")"):                                             # "Name (Posted by ..." cut
        s = s[:s.rfind("(")]
    s = re.sub(r"^\w{1,3}>", "", s.strip(" .,;:-–—"))                           # imported account "w>Name"
    s = re.sub(r"^(?:[a-z]{2,3}:)?" + USER_NS + r":", "", s, flags=re.I)
    s = re.sub(r"^by\s+", "", s, flags=re.I)
    s = re.sub(r"~\w*wiki$", "", s).replace("_", " ").strip(" .,;:-–—")
    s = re.split(r"(?<!\bDr)(?<!\bMr)(?<!\bMs)(?<!\bSt)(?<!\bJr)(?<=\w\w)\. ", s)[0]   # "Antoine. Voir ..." -> Antoine
    parts = [re.sub(r"^[a-z]{2,3}:", "", p.strip()) for p in re.split(r" / |, ", s)]
    if len(parts) > 1 and len(set(parts)) == 1:                                 # "Name / Name", "de:Name, Name"
        s = parts[0]
    if s.lower() in NO_VALUE or len(s) > 80 or NOT_A_NAME.search(s) or BOT.search(s) or OWN_WORK.match(s):
        return ""
    return s


def credit_name(credit):
    """The extmetadata Credit as a name: Wellcome's gallery lines -> "Wellcome Collection"; "own work" in any
    language -> "OWN"; a URL, a file name or a sentence about where it came from -> ""."""
    c = re.sub(r"\s+", " ", ZERO_WIDTH.sub("", strip_html(credit))).strip()
    if re.search(r"wellcome", c, re.I):
        return "Wellcome Collection"
    if OWN_WORK.match(c):
        return "OWN"
    return clean_name(c)


def author_of(em, uploader=""):
    """The name to credit from a file's extmetadata: Artist, else Attribution, else a Credit that is a name; a
    Credit saying "own work" means the uploader made it (when known); otherwise ""."""
    for key in ("Artist", "Attribution"):
        a = ZERO_WIDTH.sub("", strip_html(em.get(key, {}).get("value", "")))
        if a.lower() not in NO_VALUE:
            return a[:200]
    c = credit_name(em.get("Credit", {}).get("value", ""))
    return clean_name(uploader) if c == "OWN" else c


LINK = (r"(\[\[(?!:?(?:category|kategorie|catégorie|categoría|file|image|bild):)[^\]\n]+\]\]|"
        r"\[https?://[^\s\]]+ [^\]\n]+\])")
NAME = r"([A-ZÀ-Ý][\w'’.-]+(?: (?:[A-ZÀ-Ý][\w'’.-]+|\"[^\"\n]{1,20}\")){0,3})"   # 1-4 capitalised words, a "nick"
FIELD = re.compile(r"^[ \t]*\|[ \t]*(author|photographer|artist|creator|autor|auteur|fotograf)[ \t]*=[ \t]*(.*)$",
                   re.I | re.M)
LINE_FIELD = re.compile(r"^[ \t*#:]*(?:\[\[)?'{0,3}(author|photographer(?:/painter)?|creator|autor|auteur|"
                        r"fotograf[oa]?)'{0,3}(?:\]\])?[ \t]*:[ \t]*'{0,3}[ \t]*(.+)$", re.I | re.M)
PHRASE = re.compile(
    r"(?:courtesy of|credit\s*:|taken by|photographed by|photography person|"
    r"(?:photo|image|picture|foto)[ \t]+(?:taken[ \t]+)?by(?:[ \t]+[^\[\]\n]{0,25}?)?|tomada por|aufgenommen von|"
    r"\bpar|\bfot\.|写真|copyright[ \t]*(?:©|\(c\)|&copy;)?[ \t]*(?:\d{4})?)[ \t]*" + LINK, re.I)
BY_USER = re.compile(r"\bby[ \t]+(?:[^\[\]\n]{0,25}?[ \t])?(\[\[[^\]\n]*" + USER_NS + r":[^\]\n]+\]\])", re.I)
PLAIN_PHRASE = re.compile(r"(?i:photographed by|photo(?:graph)?(?: taken)? by|image by|picture(?: taken)? by|"
                          r"taken by|\bpar|photography person|\bfoto:|copyright(?:\s*(?:©|\(c\)|&copy;))?"
                          r"(?:\s*\d{4})?)\s+(?!Me\b)" + NAME)
PHOTO_BY = re.compile(r"(?i:\b(?:photo\w*|picture|image)\b)[^.\n]{0,100}?\bby ([A-ZÀ-Ý][\w'’.-]+"
                      r"(?: [A-ZÀ-Ý][\w'’.-]+){1,3})")       # "Photo of ... taken in Tucson ... by Hayford Peirce"
FLICKR_PASS = re.compile(r"\{\{\s*User:FlickreviewR/reviewed-pass\s*\|\s*([^|}]+)")
FLICKR_URL = re.compile(r"flickr\.com/photos/([A-Za-z][\w-]+)/\d+")
ORIGINAL = re.compile(r"(?:original(?:ly)? upload(?:ed|er)(?: was| by)?|first uploaded\b.{0,120}?\bby|"
                      r"uploaded\b.{0,80}?\bby|\bfrom)\s+(\[\[[^\]]*" + USER_NS + r":[^\]]+\]\])", re.I)
UPLOADED_BY = re.compile(r"(?:first uploaded\b.{0,120}?\bby|uploaded\b.{0,80}?\bby)\s+(?:user\s+)?"
                         r"(\[\[:\w+:[^\]]+\]\]|[\w.\-]+(?= \())", re.I)
SELF = re.compile(r"\{\{\s*(self\d?|own|own work|pd-self|gfdl-self|cc-by(-sa)?-[\d.]+-self)\s*[|}]", re.I)
USER_TEMPLATE = re.compile(r"\{\{\s*User:([^/|}]+)/", re.I)
OWN_PHRASE = re.compile(r"\b(own work|my own (work|photo\w*|picture)|own photograph\w*|by myself|taken by me|"
                        r"i took (this|the) (picture|photo\w*)|source\s*:\s*self\b|eigene[sn]? (werk|foto)|"
                        r"travail personnel|trabajo propio|selbst ?fotografiert)\b", re.I)
LOG_USER = re.compile(r"\[\[(?:w:)?:?[a-z-]{2,12}:" + USER_NS + r":([^|\]]+)", re.I)
TRANSFERRED = re.compile(r"copied from|original description|originally uploaded|original upload log|"
                         r"\bfrom (the )?\w+ (wiki|wikipedia)\b|https?://\w+\.(wikipedia|wikitravel|wikivoyage)\.|"
                         r"\[\[(wikipedia|w):[a-z-]{2,12}:", re.I)
NOT_THE_AUTHOR = re.compile(r"(retouch|modifi|crop|edit|upload|transfer|mov|convert|scann|restor|derivat|vectori|"
                            r"prepar|cook|serv|bak)\w*[ \t]+by\b", re.I)
PHOTO_LINE = re.compile(r"^[ \t*]*(?i:photo|foto|photographie)[ \t]+" + NAME, re.M)   # "Photo JH Mora, mai 2005"
FILE_NS = r"(?:image|file|bild|datei|fichier|archivo|plik|immagine)"
ORIGINAL_BY = re.compile(r"original (?:photo\w*|picture|image|work)[ \t]+by[ \t]+(" + LINK[1:-1] + r"|" + NAME[1:-1]
                         + r")", re.I)
DERIVED = re.compile(
    r"(?:crop(?:ped)?|extracted|derived|derivative(?: work)?|detail|retouched|edited)\b[^\[\n]{0,60}?\b(?:from|of)"
    r"[ \t]*:?[ \t]*\[\[:?((?:[a-z]{2,3}:)?)" + FILE_NS + r":([^|\]\n]+)", re.I)
DERIVED_TEMPLATE = re.compile(r"\{\{\s*(?:extracted from|derived from|retouched ?picture)\s*\|[^}]*?"
                              r"(?:(?:1|orig)\s*=\s*)?(?:" + FILE_NS + r":)?([^|=}\n]+\.\w{3,4})\s*[|}]", re.I)


def derived_parent(text):
    """The file a crop / extract / derivative was made from: its Commons title; "" when the page says it is one
    but the parent is on another wiki (cannot be read here); None when it is not a derivative."""
    m = DERIVED_TEMPLATE.search(text)
    if m:
        return "File:" + m.group(1).strip().replace("_", " ")
    m = DERIVED.search(text)
    if m:
        return "" if m.group(1) else "File:" + m.group(2).strip().replace("_", " ")
    return None


PERMISSION = re.compile(r"(gave|given|granted) (me |us )?(the )?permission|with (the )?(kind )?permission|"
                        r"permission (from|of) the (photographer|author)", re.I)


def _plain(s):
    return re.sub(r"\s+", " ", strip_html(re.sub(r"\{\{[^{}]*\}\}", "", s or ""))).strip()


def author_from_wikitext(text, first_uploader):
    """(name, how) from a file page's wikitext, the first rule that names someone: an author / photographer field
    ("field"), a "photo by / courtesy of / ©" phrase ("field"), the Flickr review's author ("flickr"), the uploader on
    the original wiki ("upload-log"), the Commons first uploader when the page says it is their own work ("self"),
    the original upload log's first row ("upload-log"); ("", "") when nothing names anyone."""
    for rx in (FIELD, LINE_FIELD):
        for m in rx.finditer(text):
            if SELF.search(m.group(2)) or OWN_WORK.match(_plain(m.group(2))):
                continue
            n = clean_name(m.group(2))
            if n:
                return n, "field"
    for rx in (PHRASE, BY_USER, PLAIN_PHRASE, PHOTO_BY, PHOTO_LINE):
        for m in rx.finditer(text):
            if NOT_THE_AUTHOR.search(text[max(0, m.start() - 25):m.start() + 3]):  # "retouched by", "uploaded by"
                continue
            n = clean_name(m.group(1))
            if n:
                return n, "field"
    for m in FLICKR_PASS.finditer(text):
        n = clean_name(m.group(1))
        if n:  # the reviewed name, and its Flickr address when that differs: "VirtualErn (Flickr: dongkwan)"
            u = FLICKR_URL.search(text)
            alias = u.group(1) if u else ""
            same = re.sub(r"[\W_]", "", alias.lower()) == re.sub(r"[\W_]", "", n.lower())
            return (n if not alias or same else f"{n} (Flickr: {alias})"), "flickr"
    if re.search(r"flickrreview|flickr review", text, re.I):
        for m in FLICKR_URL.finditer(text):
            n = clean_name(m.group(1))
            if n:
                return n, "flickr"
    for rx in (ORIGINAL, UPLOADED_BY):
        for m in rx.finditer(text):
            n = clean_name(m.group(1))
            if n:
                return n, "upload-log"
    if PERMISSION.search(text):  # the uploader had someone else's permission: neither they nor the log made it
        return "", ""
    # a page moved from another wiki keeps that wiki's upload log (rows with a time and an interwiki user link):
    # its first upload is the author's, and a {{self}} copied with it means them, not the Commons uploader
    rows = [ln for ln in text.split("\n") if LOG_USER.search(ln) and re.search(r"\d{1,2}:\d{2}|\d{4}-\d{2}-\d{2}", ln)]
    users = [n for n in (clean_name(LOG_USER.search(ln).group(1)) for ln in rows) if n]
    if users:  # such logs list the newest upload first: the last row is the first upload
        return users[-1], "upload-log"
    m = USER_TEMPLATE.search(text)
    if m and not m.group(1).lower().startswith("flickreview") and clean_name(m.group(1)):
        return clean_name(m.group(1)), "self"
    own_text = re.sub(r"<nowiki>.*?</nowiki>", "", text, flags=re.S)
    for ln in own_text.split("\n"):  # "own work" next to another wiki's user: that user's, moved here by someone
        m = LOG_USER.search(ln)
        if OWN_PHRASE.search(ln) and m and clean_name(m.group(1)):
            return clean_name(m.group(1)), "self"
    # copied by hand from another wiki (FileImporter keeps the original uploads and their users): the {{self}} or
    # "my own picture" is the original uploader's, whom the page does not name
    copied = TRANSFERRED.search(text) and "FileImporter" not in text
    if not copied and (SELF.search(own_text) or OWN_PHRASE.search(own_text)):
        n = clean_name(first_uploader)
        if n:
            return n, "self"
    return "", ""


_page_cache = {}


def _cached_pages(cache_dir):
    """title -> imageinfo page of every imageinfo answer already in the cache (asked once per title)."""
    if not _page_cache:
        for sub in os.listdir(cache_dir) if os.path.isdir(cache_dir) else []:
            for fn in os.listdir(os.path.join(cache_dir, sub)):
                if not fn.endswith(".json"):
                    continue
                with open(os.path.join(cache_dir, sub, fn), "rb") as f:
                    d = json.loads(f.read())
                for p in d.get("query", {}).get("pages", []):
                    # file_infos' own answers only (with the file's sha1), not --authors' extmetadata / uploader ones
                    if "sha1" in ((p.get("imageinfo") or [{}])[0]):
                        _page_cache[p["title"]] = p
        _page_cache.setdefault("", None)
    return _page_cache


def file_infos(titles, cache_dir):
    cache = _cached_pages(cache_dir)
    todo = [t for t in titles if t not in cache]
    for i in range(0, len(todo), 50):
        batch = todo[i:i + 50]
        d = api({"action": "query", "prop": "imageinfo", "titles": "|".join(batch),
                 "iiprop": "url|size|mime|sha1|extmetadata", "iiurlwidth": THUMB_WIDTH,
                 "iiextmetadatafilter": "LicenseShortName|License|LicenseUrl|Artist|Attribution|Credit"}, cache_dir)
        norm = {n["to"]: n["from"] for n in d.get("query", {}).get("normalized", [])}
        for p in d.get("query", {}).get("pages", []):
            cache[norm.get(p["title"], p["title"])] = cache[p["title"]] = p
    out = []
    for t in titles:
        p = cache.get(t)
        if p:
            ii = (p.get("imageinfo") or [None])[0]
            if not ii:
                continue
            em = ii.get("extmetadata", {})
            out.append({
                "title": p["title"], "page": ii.get("descriptionurl"), "thumb": ii.get("thumburl"),
                "width": ii.get("width"), "height": ii.get("height"), "mime": ii.get("mime"),
                "sha1": ii.get("sha1"),
                "licence_code": em.get("License", {}).get("value", ""),
                "licence": em.get("LicenseShortName", {}).get("value", ""),
                "licence_url": em.get("LicenseUrl", {}).get("value", ""),
                "author": author_of(em),
            })
    return out


def query_pages(params, titles, cache_dir):
    """title -> the list of page objects of every answer to `params` for `titles` (50 per request), following
    `continue` (a long wikitext or a file's long upload history is split over several answers)."""
    out = {}
    for i in range(0, len(titles), 50):
        cont = {}
        while True:
            d = api(dict(params, titles="|".join(titles[i:i + 50]), **cont), cache_dir)
            norm = {n["to"]: n["from"] for n in d.get("query", {}).get("normalized", [])}
            for p in d.get("query", {}).get("pages", []):
                out.setdefault(norm.get(p["title"], p["title"]), []).append(p)
            if "continue" not in d:
                break
            cont = d["continue"]
    return out


def file_pages(titles, cache_dir):
    """title -> (extmetadata, wikitext, first uploader) of Commons files: three queries of 50 titles each,
    `continue` followed, answers cached; the first uploader is the user of the oldest upload."""
    meta = query_pages({"action": "query", "prop": "imageinfo", "iiprop": "extmetadata",
                        "iiextmetadatafilter": "Artist|Attribution|Credit|LicenseShortName|License"}, titles, cache_dir)
    text = query_pages({"action": "query", "prop": "revisions", "rvprop": "content", "rvslots": "main"}, titles,
                       cache_dir)
    ups = query_pages({"action": "query", "prop": "imageinfo", "iiprop": "user|timestamp", "iilimit": "max"}, titles,
                      cache_dir)
    out = {}
    for t in titles:
        em = {}
        for p in meta.get(t, []):
            em.update(((p.get("imageinfo") or [{}])[0]).get("extmetadata", {}))
        wikitext = ""
        for p in text.get(t, []):
            for r in p.get("revisions", []):
                wikitext = r.get("slots", {}).get("main", {}).get("content", wikitext)
        revs = [r for p in ups.get(t, []) for r in p.get("imageinfo", []) if not r.get("userhidden")]
        first = min(revs, key=lambda r: r.get("timestamp", "")).get("user", "") if revs else ""
        out[t] = (em, wikitext, first)
    return out


def credit_of(em, wikitext, first, parent=None):
    """(name, how) for one file: a crop / extract / derivative gets its parent file's author through `parent`
    (one hop; none when the parent cannot be read: never the editor); else Artist / Attribution; else the
    wikitext's rules; else a Credit that is a name (not for public domain / CC0); else ("", "")."""
    if parent is not None:
        p = derived_parent(wikitext)
        if p is not None:
            name, how = parent(p) if p else ("", "")
            if name:
                return name, "parent " + how
            # the parent is gone or names no one: only the page's own "original photo by X" (never the editor)
            m = ORIGINAL_BY.search(wikitext)
            return (clean_name(m.group(1)), "field") if m and clean_name(m.group(1)) else ("", "")
    for key in ("Artist", "Attribution"):
        name = clean_name(strip_html(em.get(key, {}).get("value", "")))
        if name:
            return name, "extmetadata"
    name, how = author_from_wikitext(wikitext, first)
    if name:
        return name, how
    c = credit_name(em.get("Credit", {}).get("value", ""))
    if c == "OWN":
        return (clean_name(first), "self") if clean_name(first) else ("", "")
    # public domain / CC0: no attribution is due, and a Credit there is mostly where the file came from
    if c and not re.search(r"public domain|^pd\b|cc0", em.get("LicenseShortName", {}).get("value", ""), re.I):
        return c, "credit"
    return "", ""


def fill_authors(attribution_csv, root, cache_dir):
    """1.9.1: the Commons pictures of a dataset's attribution.csv without an author -> <root>/authors.json
    {title: {author, how, licence}}, which write_attribution.py uses (credit_of; how = "" when nothing names the
    author). Robot policy as the rest: one request at a time with maxlag, 50 titles per request, `continue`
    followed, answers cached."""
    import pandas as pd
    df = pd.read_csv(attribution_csv, dtype=str).fillna("")
    titles = sorted(set(df.source_id[(df.source == "wikimedia") & (df.author.str.strip() == "")]))
    pages = file_pages(titles, cache_dir)

    def parent(title):
        em, wikitext, first = file_pages([title], cache_dir)[title]
        return credit_of(em, wikitext, first) if wikitext else ("", "")

    out = {}
    for t in titles:
        em, wikitext, first = pages[t]
        name, how = credit_of(em, wikitext, first, parent)
        out[t] = {"author": name, "how": how, "licence": em.get("LicenseShortName", {}).get("value", "")}
    with open(os.path.join(root, "authors.json"), "w", encoding="utf-8", newline="\n") as f:
        json.dump(out, f, ensure_ascii=False, indent=1, sort_keys=True)
    hows = pd.Series([v["how"] or "none" for v in out.values()]).value_counts().to_dict()
    print(len(titles), "Commons files without an author;", sum(bool(v["author"]) for v in out.values()), "named",
          hows, flush=True)


def licence_ok(info):
    code = (info["licence_code"] or "").strip().lower()
    short = (info["licence"] or "").strip().lower()
    if not (LICENCE_OK.match(code) or LICENCE_OK.match(short)):
        return False
    bad = ("nc", "nd", "fair use", "non-commercial", "noncommercial", "no derivatives")
    return not any(re.search(rf"\b{b}\b", code + " " + short) for b in bad)


def download(info, img_dir):
    path = os.path.join(img_dir, info["sha1"] + ".jpg")
    if os.path.exists(path):
        return True
    for attempt in range(6):
        try:
            r = session.get(info["thumb"], timeout=60)
        except requests.RequestException:
            r = None
        if r is not None and r.status_code == 200:
            try:
                im = Image.open(io.BytesIO(r.content))
                im = ImageOps.exif_transpose(im).convert("RGB")
            except Exception:
                return False
            w, h = im.size
            s = SHORT_SIDE / min(w, h)
            if s < 1:
                im = im.resize((round(w * s), round(h * s)), Image.BICUBIC)
            # two candidates can be the same file (same sha1): each thread writes its own temporary file
            tmp = f"{path}.{threading.get_ident()}.tmp"
            im.save(tmp, "JPEG", quality=90)
            try:
                os.replace(tmp, path)
            except OSError:
                if not os.path.exists(path):
                    raise
                os.remove(tmp)
            return True
        if r is not None and r.status_code in (403, 404):
            return False
        time.sleep(min(120, 5 * 2 ** attempt))
    return False


def plan(args, root, cache_dir):
    """Phase 1: API only. Free-licence photos per class -> candidates.jsonl."""
    import pandas as pd
    oi_n = {}
    for name in ("meta.parquet", "assign.parquet"):  # Open Images photos downloaded (else assigned)
        p = os.path.join(args.work, "oi", name)
        if os.path.exists(p):
            oi_n = pd.read_parquet(p).groupby("cls").size().to_dict()
            break
    per_class, owners = {}, {}
    for c in CLASSES:
        cats = c.get("wikimedia") or []
        if not cats:
            continue
        found, seen, via = {}, set(), {}
        searches = {"search:": ("title", 1), "text:": ("text", 2), "depicts:": ("depicts", 1)}
        for spec in cats:  # categories first: a file in the dish's own category counts as found there
            if spec.split(":", 1)[0] + ":" in searches:
                continue
            name, _, depth = spec.partition("|")
            cat = "Category:" + name
            seen.add(cat)
            category_files(cat, int(depth or 1), cache_dir, seen, found, ingredient=c["rank"] <= 2)
        for t in found:
            via[t] = "category"
        for spec in cats:
            prefix = spec.split(":", 1)[0] + ":"
            if prefix in searches:
                mode, level = searches[prefix]
                search_files(spec[len(prefix):], cache_dir, found, level=level, mode=mode, via=via)
        titles = list(found)
        infos = [i for i in file_infos(titles, cache_dir)
                 if i["thumb"] and i["sha1"] and (i["mime"] in ("image/jpeg", "image/png", "image/webp"))
                 and min(i["width"] or 0, i["height"] or 0) >= 240]
        ok = [dict(i, via=via.get(i["title"], "category")) for i in infos if licence_ok(i)]
        per_class[c["id"]] = ok
        for i in ok:
            # (not only full text, rank, -level): a file a class found by category, file name or "depicts" is not
            # taken by a class that only found it in the full text; then the more specific class wins, then the one
            # whose own category holds the file
            owners.setdefault(i["sha1"], {})[c["id"]] = (i["via"] != "text", c["rank"], -found.get(i["title"], 9))
        print(f"{c['id']}: {len(titles)} files, {len(infos)} photos, {len(ok)} free", flush=True)

    def winner(sha1):
        o = sorted(owners[sha1].items(), key=lambda kv: kv[1], reverse=True)
        return o[0][0] if len(o) == 1 or o[0][1] > o[1][1] else None

    n = 0
    with open(os.path.join(root, "candidates.jsonl"), "w", encoding="utf-8", newline="\n") as f:
        for cid, ok in per_class.items():
            # a photo filed under several of our classes goes to the most specific one; a tie: not used
            ok = [i for i in ok if winner(i["sha1"]) == cid]
            cap = min(args.max_per_class, max(MIN_WM, CLASS_TARGET - oi_n.get(cid, 0)))
            for i in ok[:cap]:
                f.write(json.dumps(dict(i, **{"class": cid}), ensure_ascii=False) + "\n")
                n += 1
    print("candidates:", n, flush=True)


def fetch_all(args, root):
    """Phase 2: download the thumbnails of candidates.jsonl -> manifest.jsonl."""
    img_dir = os.path.join(args.work, "images", "wm")
    os.makedirs(img_dir, exist_ok=True)
    with open(os.path.join(root, "candidates.jsonl"), encoding="utf-8") as f:
        cands = [json.loads(line) for line in f]
    # thin classes first: the photos that bring a class to FIRST_TIER (with its Open Images photos) come
    # before the rest, so a partial run still helps every class
    import pandas as pd
    p = os.path.join(args.work, "oi", "meta.parquet")
    oi_n = pd.read_parquet(p).groupby("cls").size().to_dict() if os.path.exists(p) else {}
    seen = {}
    for i in cands:
        k = seen[i["class"]] = seen.get(i["class"], 0) + 1
        i["_tier"] = 0 if k + oi_n.get(i["class"], 0) <= FIRST_TIER else 1
    cands.sort(key=lambda i: i["_tier"])
    for i in cands:
        del i["_tier"]
    kept = []
    with cf.ThreadPoolExecutor(min(args.threads, MAX_DOWNLOADS)) as pool:
        for k, (i, ok) in enumerate(zip(cands, pool.map(lambda i: download(i, img_dir), cands))):
            if ok:
                kept.append(i)
            if k % 2000 == 0:
                print(f"{k}/{len(cands)} downloaded {len(kept)}", flush=True)
    with open(os.path.join(root, "manifest.jsonl"), "w", encoding="utf-8", newline="\n") as f:
        for k in kept:
            f.write(json.dumps(k, ensure_ascii=False) + "\n")
    print("kept", len(kept), "of", len(cands), flush=True)


MIN_WM = 150         # always take at least this many Commons photos for a class (when they exist)
CLASS_TARGET = 1100  # otherwise only what Open Images doesn't cover
FIRST_TIER = 350     # download order: every class up to this many photos first


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--work", default="D:/FoodML")
    ap.add_argument("--threads", type=int, default=MAX_DOWNLOADS, help="parallel downloads (at most 2)")
    ap.add_argument("--max-per-class", type=int, default=800)
    ap.add_argument("--plan", action="store_true", help="only the API phase")
    ap.add_argument("--download", action="store_true", help="only the download phase")
    ap.add_argument("--authors", default="", help="only: a dataset's attribution.csv -> <work>/wm/authors.json, "
                                                  "the authors of its Commons pictures that have none")
    args = ap.parse_args()
    root = os.path.join(args.work, "wm")
    cache_dir = os.path.join(root, "cache")
    os.makedirs(root, exist_ok=True)
    if args.authors:
        fill_authors(args.authors, root, cache_dir)
        return
    if args.plan or not args.download:
        plan(args, root, cache_dir)
    if args.download or not args.plan:
        fetch_all(args, root)


if __name__ == "__main__":
    main()
