"""Searches for the foods added in the catalog round of November 2026 (AUDIT.md, last section): the words people type
find the new food by its English or Spanish name, with the app's normalisation and tiers (test_fooddb's mirror of
FoodSearch.kt). Kept apart from test_fooddb.SearchTest so both lists can change independently.

    python -m unittest discover -s tools/food-db -p "test_*.py"
"""
import os
import re
import sys
import unittest

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import build  # noqa: E402
from test_fooddb import normalize, tier  # noqa: E402

ALIASES = os.path.join(build.REPO, 'tools', 'i18n', 'src', 'master', '97_food_aliases.txt')
# The round's rows are the mapping.txt lines after this comment (ids of 1.9.1 come before it).
ROUND_START = '# --- November 2026 round'
NEW_FOODS = 166
ROUND_HEADER = '# Foods added in the catalog round of November 2026'


def new_rows():
    with open(build.MAPPING, encoding='utf-8') as f:
        start = next(n for n, line in enumerate(f, 1) if line.startswith(ROUND_START))
    return [r for r in build.read_mapping() if r['line'] > start]

SEARCHES = [
    # everyday gaps
    ('carambola', 'starfruit'), ('tamarindo', 'tamarind'), ('mango deshidratado', 'dried_mango'),
    ('col china', 'chinese_cabbage'), ('pak choi', 'bok_choy'), ('chalota', 'shallot'), ('tirabeques', 'snow_peas'),
    ('okra', 'okra'), ('daikon', 'daikon'), ('alcaparras', 'capers'), ('jalapeno', 'jalapeno'),
    ('tomates secos', 'sun_dried_tomatoes'), ('cilantro', 'coriander'), ('hierbabuena', 'mint'),
    ('patatas asadas', 'roast_potatoes'), ('patatas fritas al horno', 'oven_chips'), ('arroz glutinoso', 'sticky_rice'),
    ('fideos instantaneos', 'instant_noodles'), ('soba', 'soba'), ('fideos de cristal', 'glass_noodles'),
    ('cebada', 'pearl_barley'), ('naan', 'naan'), ('chapati', 'chapati'), ('roti', 'chapati'), ('paratha', 'paratha'),
    ('muffin ingles', 'english_muffin'), ('masa filo', 'phyllo'), ('papel de arroz', 'rice_paper'),
    ('pechuga con piel', 'chicken_breast_skin'), ('carne picada magra', 'minced_beef_lean'),
    ('carne picada de cordero', 'minced_lamb'), ('carne picada de cerdo', 'minced_pork_raw'),
    ('bratwurst', 'bratwurst'), ('kielbasa', 'kielbasa'), ('pancetta', 'pancetta'), ('bresaola', 'bresaola'),
    ('muslo con piel', 'chicken_thigh_skin'), ('palomitas sin aceite', 'popcorn_plain'),
    ('cacahuetes sin sal', 'peanuts_unsalted'), ('tofu frito', 'fried_tofu'), ('tilapia', 'tilapia'), ('eglefino', 'haddock'), ('carbonero', 'pollock'), ('rollmops', 'pickled_herring'),
    ('salmon en lata', 'canned_salmon'), ('caviar', 'caviar'), ('huevas', 'caviar'), ('caballa ahumada', 'smoked_mackerel'),
    ('ricotta', 'ricotta'), ('pecorino', 'pecorino'), ('gruyere', 'gruyere'), ('comte', 'gruyere'),
    ('nata agria', 'sour_cream'), ('smetana', 'sour_cream'), ('creme fraiche', 'creme_fraiche'),
    ('leche evaporada', 'evaporated_milk'), ('aceite de colza', 'rapeseed_oil'), ('canola', 'rapeseed_oil'),
    ('aceite de cacahuete', 'peanut_oil'), ('ghee', 'ghee'), ('jerky', 'beef_jerky'),
    ('frutos secos y pasas', 'trail_mix'), ('senbei', 'rice_crackers'), ('patatas de gamba', 'prawn_crackers'),
    ('natto', 'natto'), ('frijoles refritos', 'refried_beans'), ('cantucci', 'biscotti'), ('selva negra', 'black_forest_cake'),
    ('tarta tatin', 'tarte_tatin'), ('yogur helado', 'frozen_yogurt'), ('sirope de agave', 'agave_syrup'), ('sake', 'sake'),
    ('cerveza de trigo', 'wheat_beer'), ('bubble tea', 'bubble_tea'), ('mayonesa light', 'light_mayonnaise'),
    ('sriracha', 'sriracha'), ('teriyaki', 'teriyaki_sauce'), ('salsa de ostras', 'oyster_sauce'),
    ('salsa de pescado', 'fish_sauce'), ('hoisin', 'hoisin_sauce'), ('worcestershire', 'worcestershire_sauce'),
    ('salsa tartara', 'tartar_sauce'), ('salsa cesar', 'caesar_dressing'), ('miso', 'miso'), ('wasabi', 'wasabi'),
    ('salsa de cacahuete', 'peanut_sauce'), ('tiras de pollo', 'chicken_tenders'),
    # dishes of the app's cuisines
    ('chana masala', 'chana_masala'), ('palak paneer', 'palak_paneer'), ('aloo gobi', 'aloo_gobi'), ('dosa', 'dosa'),
    ('raita', 'raita'), ('chai', 'masala_chai'), ('lassi', 'lassi'), ('karaage', 'karaage'), ('yakitori', 'yakitori'),
    ('gyudon', 'gyudon'), ('oyakodon', 'oyakodon'), ('okonomiyaki', 'okonomiyaki'), ('tteokbokki', 'tteokbokki'),
    ('japchae', 'japchae'), ('kimchi jjigae', 'kimchi_jjigae'), ('gimbap', 'gimbap'), ('pollo frito coreano', 'korean_fried_chicken'),
    ('banh mi', 'banh_mi'), ('goi cuon', 'goi_cuon'), ('rollitos frescos', 'goi_cuon'), ('bun cha', 'bun_cha'),
    ('banh xeo', 'banh_xeo'), ('cafe vietnamita', 'ca_phe_sua_da'), ('nasi goreng', 'nasi_goreng'),
    ('mie goreng', 'mie_goreng'), ('satay', 'sate_ayam'), ('gado gado', 'gado_gado'), ('rendang', 'rendang'),
    ('soto ayam', 'soto_ayam'), ('sambal', 'sambal'), ('congee', 'congee'), ('sopa wonton', 'wonton_soup'),
    ('sopa agripicante', 'hot_sour_soup'), ('mapo tofu', 'mapo_tofu'), ('char siu', 'char_siu'),
    ('huevos con tomate', 'tomato_egg_stir_fry'), ('jiaozi', 'steamed_dumplings'), ('lahmacun', 'lahmacun'),
    ('menemen', 'menemen'), ('kofte', 'kofte'), ('sopa de lentejas', 'mercimek_corbasi'), ('borek', 'borek'),
    ('ayran', 'ayran'), ('ful medames', 'ful_medames'), ('mujaddara', 'mujaddara'), ('fattoush', 'fattoush'),
    ('kibbeh', 'kibbeh'), ('kabsa', 'kabsa'), ('koshari', 'koshari'), ('harira', 'harira'), ('bigos', 'bigos'),
    ('golabki', 'golabki'), ('schnitzel', 'pork_schnitzel'), ('escalope de cerdo', 'pork_schnitzel'), ('borsch', 'borscht'),
    ('borscht', 'borscht'), ('pelmeni', 'pelmeni'), ('syrniki', 'syrniki'), ('stroganoff', 'beef_stroganoff'),
    ('plov', 'plov'), ('feijoada', 'feijoada'), ('arroz con frijoles', 'rice_and_beans'), ('coxinha', 'coxinha'),
    ('brigadeiro', 'brigadeiro'), ('caldo verde', 'caldo_verde'), ('bacalao a la bras', 'bacalhau_a_bras'),
    ('moqueca', 'moqueca'), ('currywurst', 'currywurst'), ('ensalada de patata alemana', 'german_potato_salad'),
    ('spatzle', 'spaetzle'), ('kasespatzle', 'kaesespaetzle'), ('flammkuchen', 'flammkuchen'),
    ('apfelschorle', 'apfelschorle'), ('bourguignon', 'boeuf_bourguignon'), ('tartiflette', 'tartiflette'),
    ('ensalada nizarda', 'salade_nicoise'), ('amatriciana', 'amatriciana'), ('pasta e fagioli', 'pasta_e_fagioli'),
    ('tamal', 'tamales'), ('pupusa', 'pupusa'), ('empanada argentina', 'empanada_argentina'), ('choripan', 'choripan'),
    ('chimichurri', 'chimichurri'), ('tres leches', 'tres_leches'), ('alfajor', 'alfajor'),
    # English
    ('starfruit', 'starfruit'), ('napa', 'chinese_cabbage'), ('bok choy', 'bok_choy'), ('mangetout', 'snow_peas'),
    ('roast potatoes', 'roast_potatoes'), ('oven chips', 'oven_chips'), ('instant noodles', 'instant_noodles'),
    ('lean minced beef', 'minced_beef_lean'), ('sour cream', 'sour_cream'), ('rapeseed', 'rapeseed_oil'),
    ('trail mix', 'trail_mix'), ('prawn crackers', 'prawn_crackers'), ('black forest', 'black_forest_cake'),
    ('fish sauce', 'fish_sauce'), ('chicken tenders', 'chicken_tenders'), ('chickpea curry', 'chana_masala'),
    ('fresh spring rolls', 'goi_cuon'), ('chicken satay', 'sate_ayam'), ('rice porridge', 'congee'),
    ('pork schnitzel', 'pork_schnitzel'), ('rice and beans', 'rice_and_beans'), ('german potato salad', 'german_potato_salad'),
    ('beef empanada', 'empanada_argentina'), ('tamale', 'tamales'),
]


class NewFoodsSearchTest(unittest.TestCase):
    def test_common_names_find_the_new_food(self):
        by_id = {r['id']: r for r in build.read_mapping()}
        for query, fid in SEARCHES:
            self.assertIn(fid, by_id, query)
            r = by_id[fid]
            q = normalize(query)
            self.assertTrue(tier(normalize(r['es']), q) or tier(normalize(r['en']), q),
                            f'{query!r} does not find {fid} ({r["en"]} / {r["es"]})')

    def test_new_foods_are_not_visual(self):
        # The photo model's class list is fixed: the round adds no class.
        new = new_rows()
        self.assertEqual(len(new), NEW_FOODS)
        for r in new:
            self.assertEqual(r['visual'], '0', r['id'])

    def test_aliases_of_new_foods_are_not_names(self):
        # An alias never equals a food's displayed name in its language (its own or another's), counting a name
        # without its qualifier ("Col china, cruda" -> "col china"), and only names a food of this round.
        rows = build.read_mapping()
        new = {r['id'] for r in new_rows()}
        names = {lang: set() for lang in ('en', 'es')}
        for r in rows:
            for lang in names:
                names[lang] |= {normalize(r[lang]), normalize(re.split(r'[,(]', r[lang])[0])}
        # The file also holds the aliases of the older foods: this round's lines come after its own header.
        with open(ALIASES, encoding='utf-8') as f:
            text = f.read()
        self.assertIn(ROUND_HEADER, text)
        lines = [l for l in text.split(ROUND_HEADER, 1)[1].split('\n') if l.startswith('fda_')]
        self.assertTrue(lines)
        for line in lines:
            key, value = line.split(' = ', 1)
            self.assertIn(key[4:], new, key)
            parts = value.split(' ||| ')
            self.assertEqual(len(parts), 2, key)
            self.assertNotEqual(parts, ['-', '-'], key)
            for lang, part in zip(('en', 'es'), parts):
                if part.strip() == '-':
                    continue
                for alias in (a.strip() for a in part.split(',')):
                    self.assertTrue(alias, key)
                    self.assertFalse(normalize(alias) in names[lang], f'{key} [{lang}] {alias!r} is a food name')


if __name__ == '__main__':
    unittest.main()
