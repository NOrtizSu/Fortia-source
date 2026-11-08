# Model card: Fortia food models — classifier v5, detector v3 (`food_model.tflite`, `food_detector.tflite`)

Models for the Comida tab. Everything runs on the phone, offline; the photo never leaves the device. The
classifier v5 ships with 1.9.0 and replaces v3 (1.8.0: 351 foods). v4 is v3 trained again with 17 more dishes, more
photos and a stronger teacher; v5 is v4's float model quantised to int8 with a longer quantisation-aware
fine-tuning (see "v5"). The detector is v3's (since 1.8.0). Both replaced the 1.6.0 models (v2: fp16, 17.7 +
5.3 MB, test top-1 56.4 % / top-5 81.7 %). v3's and 1.6.0's numbers are quoted where they help the comparison.

## Summary

| | Classifier `food_model.tflite` | Detector `food_detector.tflite` |
|---|---|---|
| What | photo or item crop → **368 foods/dishes + `_not_food`** (`classes.csv`, output order); 2nd output `log_grams` (grams suggestion); 3rd output `embedding` (960 values: "products you already scanned") | photo → up to 10 "food item" boxes (one class), NMS in the graph |
| Use in the app | top 5 shown, **the user confirms**; the grams estimate only pre-fills the amount ("≈ 180 g (estimated)"); the embedding matches a photo of a package with the Open Food Facts photos of the products the user scanned (offered, never logged) | ≥ 2 items → each is cropped and classified ("several foods per photo"); 0-1 → the whole photo |
| Architecture | MobileNetV4-Conv-Medium with its head narrowed to 640 units (8.0 M parameters), 320 × 320 input | YOLO11n (2.6 M parameters), 320 × 320 input |
| Starting weights | the v3 classifier (from the 1.6.0 one, from timm `mobilenetv4_conv_medium.e250_r384_in12k_ft_in1k`, ImageNet-12k + 1k, Apache-2.0); trained to match a teacher built on SigLIP 2 ViT-L/16 (Apache-2.0, training only) | the 1.6.0 detector (Ultralytics YOLO11n COCO, AGPL-3.0, fine-tuned), exported again |
| Training data | 214 k training pictures: Open Images V7 photos and box crops (CC BY 2.0 / CC BY 4.0), Wikimedia Commons (CC0/PD/CC BY/CC BY-SA), MyFoodRepo item crops (CC BY 4.0), SNAPMe phone photos (CC BY-SA 4.0), 392 synthetic pictures of 10 rare dishes (FLUX.2 [klein] 4B and its Qwen3-4B text encoder, Apache-2.0); grams head: Nutrition5k (CC BY 4.0) | 108 k photos: Open Images V7 boxes, MyFoodRepo polygons → boxes (1.6.0) |
| File | **full int8** TFLite (float32 input/outputs), **8.96 MB** | **dynamic-range int8** (int8 weights, float activations), **2.81 MB** |
| Total | **11.77 MB** (1.6.0: 23.0 MB) | |
| Test | 1.6.0 test pictures: top-1 **58.9 %**, top-5 **84.0 %** (v4.1: 58.5 / 83.6; v3: 57.9 / 83.0; 1.6.0 model: 56.4 / 81.7); 1.5.0 test photos 57.5 / 83.3 % (v4.1: 57.0 / 82.8; v3: 56.7 / 82.5; 1.6.0: 54.3 / 80.5; 1.5.0: 50.5 / 77.3); the 17 new dishes 48.0 / 78.1 % (512 real photos) — the shipped int8 file (v5) | as 1.6.0 (the int8-weight file gives the fp16 numbers): MyFoodRepo phone photos, 1 item P 0.86 R 0.96; 2-3 items P 0.82 R 0.59; 4+ items P 0.81 R 0.31 |
| Speed | emulator (x86-64 AVD, debug build, 2026-11-06), measured with v4's file (v4.1 and v5 have the identical layers and size; v4.1's re-check on the emulator gave the same times): single food 0.31-0.49 s warm / 0.91 s cold; plate of 3 foods 0.62-0.68 s warm / 1.11 s cold (detector + classifier runs, photo decode excluded; v3 in the same session: 0.49 / 0.86 s and 0.74-0.76 / 1.15 s) | |
| Trained | 2026-11-05/07, `tools/food-model/` (`train.py` run `cls4` = v4's float model; `qat.py` 6 000 steps → `runs/v5/cls5b`; the int8 grams head and the export `runs/v5/cls5bf` = v5; v4 = `cls4q`, v4.1 = `cls4r`) | 2026-11-03 (`det1`), exported 2026-11-04 |

The accuracy targets were top-1 ≥ 60 % / top-5 ≥ 85 % on the 1.6.0 test pictures; **they were not reached**
(58.9 / 84.0: +1.0 / +1.0 points over v3 and +2.5 / +2.3 over 1.6.0, with 39 more classes than 1.6.0; the float
model before int8: 59.6 / 84.2). The size target (all food model files ≤ 12 MB) and the speed target (≤ 1.5 s on
the emulator, cold and warm: at most 1.11 s) were reached.

## Intended use and limits

- Suggestions only. The user always confirms the food and the amount; nothing is logged automatically.
- Meant for meal photos from above or at an angle; several foods on a plate are found by the detector (2-6 items).
- **Grams**: a rough suggestion from the picture's content, calibrated on one cafeteria dataset (see below). It
  does not know the real size of anything in the photo; a close-up of a small bowl and a wide shot of a big plate
  can look alike. The user's amount always wins.
- **Products you already scanned**: the embedding only compares a photo with the stored front photos of the
  user's own barcode products; a match is offered ("Is this …?"), never logged. Not a barcode reader, not a
  general product recogniser.
- Not meant for: drinks in opaque cups, medical or dietary decisions.
- Classes are visual groups (e.g. `potato` = boiled/cooked potato, `couscous` also bulgur, `water` = a glass of
  still or sparkling water, `mixed_vegetables` = cooked mixed vegetables / menestra); the catalog's variants
  (paella de marisco, salmorejo for gazpacho…) are offered by the app after recognition.

## Classes (v4)

`classes.csv` = `classes_v4.csv` = `.omc/handoffs/2026-11-04/food_classes_v4.csv`: the **351 classes of v3 kept**
(same ids, same order: the 329 of 1.6.0 and the 22 v3 added — edamame, baked beans, black pudding, pork belly,
sardines, chestnuts, turrón, patatas bravas, onion rings, clam chowder, mille-feuille, gnocchi, baklava, kimchi,
fajitas, chicken teriyaki, marshmallows, enchiladas, stuffed peppers, quail eggs, tempeh, marzipan) and **17 new**,
+ `_not_food` last: kale, celery, deviled eggs, pistachios, arancini, minestrone, French onion soup, moussaka,
horchata, cider, kumquat, polenta, sobrasada, cocido, roscón de Reyes, white asparagus, arepa (all already
catalog foods; the catalog marks them visual). Rule: a class needs ≥ 150 training pictures and, new in v4, ≥ 20
**real** test photos (the new ones have 154-353 training pictures and 20-61 test photos). Still under it, so not
visual (training / test pictures found): quince paste 111 / 14, meatloaf 106 / 18, shepherd's pie 98 / 21,
fettuccine Alfredo 98 / 16, dal 98 / 8, chicken tagine 96 / 26, huevos rancheros 94 / 8, carpaccio 86 / 19,
polvorones 85 / 13, stuffed aubergine 83 / 13, shakshuka 80 / 18, açaí bowl 72 / 13, migas 68 / 16, cannelloni
61 / 12, avocado toast 60 / 5, fideuà 50 / 13, poke bowl 49 / 12, pimientos de Padrón 49 / 6, and under 30 for
lomo saltado, aubergine parmigiana, marmitako, ensaimada, salmorejo, huevos rotos, spaghetti alle vongole, papas
arrugadas, scallops, tarta de Santiago, leche frita, tocino de cielo, berenjenas con miel, bacalao al pil-pil,
arroz a la cubana, crema catalana, zarzuela, huevos a la flamenca, grilled vegetables (the free sources have no
more photos of them).

## Licence

The classifier files (`food_model.tflite`, `food_model.json`) are AGPL-3.0 like the app and, at your choice, also
CC BY-SA 4.0 (some training photos are CC BY-SA: Wikimedia Commons, SNAPMe); the detector files are AGPL-3.0 only
(they derive from Ultralytics YOLO11n). Details and credits: `docs/third-party/food-model/README.md`.

## Data

**Sources (licence-clean only; details and every picture: `docs/third-party/food-model/`).** As in 1.6.0 (Open
Images V7 labels and boxes, Wikimedia Commons, MyFoodRepo / Food Recognition Benchmark 2022, Nutrition5k for grams)
plus, for the new classes: Open Images photos of their labels, Commons categories and a **Commons file-name
search** (files named after the dish, e.g. "patatas bravas"; searches that returned paintings or places named like
a dish — Carpaccio, Canelones — were removed, and every new Commons photo had to pass the 1.6.0 classifier's
`_not_food` check, p < 0.4), and MyFoodRepo items of the new classes. No research-only datasets (Food-101,
UEC-Food, ISIA, Food2K…). Open Food Facts product photos (CC BY-SA 3.0) were used **only to evaluate** the
embedding, never for training.

**v4 adds** (every source recorded in `docs/third-party/food-model/` before it was downloaded):
- **Commons, deeper**: each candidate's Wikidata item (CC0) and its names in ~10 languages, then the Commons
  full-text search and the files whose structured data "depicts" (P180) the dish, following the Wikimedia robot
  policy: 8 248 new files. Every new Commons photo passed a **food / not-food layer on SigLIP 2 ViT-L features**
  (3 787 dropped, + 363 of the base classes) and, for full-text hits, a **class-consistency check** (its own class
  among the 2 nearest class centroids and as typical as the class's other photos: 1 906 more dropped).
- **SNAPMe** (USDA-ARS, CC BY-SA 4.0): 464 single-food phone photos of US home meals whose food record maps to one
  of our classes (382 train, 38 val, 44 test).
- **Synthetic photos** for the 10 dishes still just short of 150 training pictures: 392 images made with FLUX.2
  [klein] 4B (Black Forest Labs; its text encoder is Qwen3-4B; both Apache-2.0), described dishes on varied plates, places and light. **Training split only**, at most a
  third of a class's training pictures (14-33 %); validation and test are real photos. Model, prompt and seed of
  each: `docs/third-party/food-model/synthetic.csv.gz`.
- Top-up photos for 11 of the classes v3 added.

**Dataset.** The 1.6.0 pictures keep their split and label, so the 1.6.0 test pictures (`test_v2.csv`, 15 763)
and the 1.5.0 ones (`test_v1.csv`, 10 157) remain fair comparisons; the v3 pictures keep theirs too; new photos
follow the same near-duplicate merging and split rules (the new classes keep 15 % of their real photos for test).

| Split | Pictures | of which crops | v3 | 1.6.0 |
|---|---|---|---|---|
| train | 213 710 | 68 639 | 210 167 | 205 473 |
| val | 12 171 | 3 768 | 11 978 | 11 700 |
| test | 16 765 | 3 166 | 16 207 | 15 763 |

## Classifier training

**v4** (`train.py` run `cls4`):
- **Warm start** from v3 (its 640-unit head; the 17 new classes start as the mean of the old classifier rows).
- **Teacher**: as v3's but on **SigLIP 2 ViT-L/16** features (`vit_large_patch16_siglip_256.v2_webli`, Apache-2.0;
  +3 points top-1 over ViT-B/16 as a probe), geometric mean with the v3 classifier (weight 0.3), 4 stored views per
  training picture. Teacher on the v4 test: probe 62.7 / 86.8 %, ensemble **64.9 / 88.7 %**. Loss = 0.8 × KL to
  the teacher's view + 0.2 × label loss.
- 24 epochs (twice v3's), backbone lr 4e-5, head lr 4e-4, 256 → 288 px at epoch 8, **mixup** (0.2) on half the
  batches, otherwise as v3. ~10 min per 288-px epoch. Best = the raw weights of epoch 22 (val 58.9 / 84.0 %; the
  EMA reached 58.7 / 83.7). Training was paused once after epoch 11 and resumed from its checkpoint.
- Float results (PyTorch, before int8, no `_not_food` shift): 1.6.0 test pictures **59.6 / 84.2 %** (v3 58.1 /
  82.6), 1.5.0 test photos 57.9 / 83.2 %, v4 test 59.0 / 83.8 %.

**v3** (`cls3`, the base of v4):

- **Warm start** from the 1.6.0 classifier. Its head (960 → 1 280 → classes) is **narrowed to 640 units** to fit
  the size budget: the 640 most important hidden units are kept and the classifier layer is refitted by least
  squares on the old logits of 3 904 training pictures (logits R² 0.94, so no accuracy is lost at the start). The
  22 new classes start as the mean of the old classifier rows.
- **Distillation** (`teacher.py`): the teacher is the geometric mean of a linear layer trained on **SigLIP 2
  ViT-B/16** image features (Google, Apache-2.0, `vit_base_patch16_siglip_224.v2_webli` via timm) and the 1.6.0
  classifier (weight 0.3; it abstains on the classes it does not know), computed on **4 stored augmented views of
  every training picture**. Teacher on the v3 test: SigLIP 2 probe 60.6 / 85.5 %, ensemble **62.7 / 87.1 %**. Loss
  = 0.7 × KL to the teacher's view + 0.3 × label loss (smoothing 0.1).
- 12 epochs, batch 64, AdamW, backbone lr 4e-5, head lr 5e-4, weight decay 0.05, half an epoch of warm-up, cosine;
  EMA; progressive resizing 256 → 288 px at epoch 6; square-root class-balanced sampling, `_not_food` sampled 3 ×
  more; augmentation as 1.6.0. RTX 2060 SUPER, ~7.5 min (256 px) / ~9.5 min (288 px) per epoch. Best = the EMA of
  the last epoch (val 57.9 / 83.0 % at 288 px; 1.6.0's best was 53.4 % on its own val).
- Evaluated and exported at **320 px** (short side 366, centre crop 320), as 1.6.0.
- Float results (PyTorch, before int8, no `_not_food` shift): 1.6.0 test pictures 58.1 / 82.6 %, 1.5.0 test photos
  56.2 / 81.5 %, v3 test 57.7 / 82.4 %. Distillation moved about a third of the teacher's gap.

## Full int8

1.6.0 shipped fp16 because full int8 lost 16 points of top-1 (39.7 % vs 56.4 %). `quant_sim.py` reproduces
TFLite's int8 arithmetic in PyTorch (BatchNorm folded, per-channel int8 weights, per-tensor int8 activations
calibrated by min/max) and finds the cause: the weights are fine (int8 weights alone: −0.3 points); the
**activations** are not, mainly the residual stream of the last big stage (one per-tensor int8 scale for values up
to ±1 400 in 1.6.0, ±4 500 in v3, because of a few huge channels, while the other channels are a few units: rounded
to zero) and the pooled features before the head.

1. **Exact re-parametrisation** before export (same float function, same architecture): every channel of a
   residual stream is divided by d_c in all the convolutions that write the stream and multiplied back in the first
   linear op of every reader; the same inside every block (expansion → depthwise → projection, through the ReLUs)
   and between the last convolution and the head; d_c = max|x_c|^0.75 / max|w_c|^0.25, normalised
   (SmoothQuant-style). v3 simulated int8: 50.9 % (float 56.6 %, 2 000 val pictures).
2. **Quantisation-aware fine-tuning** (`qat.py`, 1 500 steps, batch 32, lr 1e-5): the same fake int8 with
   straight-through gradients, values outside a tensor's int8 range clipped, distillation from the float model (+
   10 % label loss), and a **penalty on each channel's batch max/min leaving its int8 range**. Without the penalty
   the fine-tuned model was good with its training ranges and bad after export, because the converter measures
   the float model's min/max again and the activations had drifted outside the ranges they were trained with.
   Simulated int8 after QAT 56.5 / 82.9 % (float 56.6 / 82.5 %).
3. The `_not_food` logit is shifted by −1.0 (see "Not food"), the grams head fitted on the int8 network's own
   features (see "Grams estimate"), and the model exported with onnx2tf 1.28.8 / TensorFlow 2.21 as full int8
   (per-channel weights, 500 val pictures for calibration, float32 input and outputs, tensor names stripped).

v3, real TFLite on the first 2 000 of the 1.6.0 test pictures (4 threads, Ryzen 7 3700X, LiteRT XNNPACK):

| Variant | Size | top-1 | top-5 | per picture |
|---|---|---|---|---|
| PyTorch float (reference) | — | 59.8 % | 83.3 % | — |
| float16 | 16.1 MB | 59.5 % | 83.3 % | 22-27 ms |
| dynamic-range int8 | 8.6 MB | 59.0 % | 83.1 % | 113 ms |
| full int8, plain (no re-parametrisation, no QAT) | 9.0 MB | 2.7 % | 5.1 % | 12.5 ms |
| **full int8 (v3 file: re-parametrised + QAT)** | **8.95 MB** | **59.2 %** | **83.8 %** | **12.7 ms** |

(The first four rows are the float model before QAT. The re-parametrised model converted to fp16 gives 57.1 %:
some re-scaled weights become too small for fp16; it is not shipped.)

**v4** goes the same way (the same re-parametrisation, QAT with the range penalty, export), with one change: it
starts much further from int8 (simulated int8 before QAT 45.0 % vs float 58.4 % on 2 000 val pictures; v3: 50.9 vs
56.6) because its activations are wider (the head's input up to ±690, the last blocks' streams re-scaled by up to
86). v3's 1 500 QAT steps (lr 1e-5) left the exported file 2.2 points under the float model (57.4 % on the 1.6.0
test pictures); **4 000 steps at lr 2e-5** bring the simulated int8 to 58.9 / 84.1 % (float 58.4 / 83.9 %) and the
first file to 58.6 / 83.7 % (float 59.6 / 84.2 %: full int8 costs 1.0 point of top-1 and 0.5 of top-5).
`_not_food` shift −1.25 (the largest that keeps food called "not food" at ≤ 2 % on the float model's val), then
−1.55 in **v4.1** (see "Not food").

**v4.1** is the same network exported again with two changes: the `_not_food` bias 0.30 lower and a new grams head
(see "Grams estimate"). The food logits and the embedding of every picture are bit-identical to v4's file
(checked on 300 test pictures; the `_not_food` logit is 5 steps of the output scale, 0.304, lower).

## v5 (the 1.9.0 file): a longer quantisation-aware fine-tuning

v5 starts from v4's float model (`cls4/eval320.pt`, the same weights) and only the int8 step changes: **6 000 QAT
steps at lr 2e-5** (v4: 4 000). Simulated int8 on 2 000 val pictures 58.7 / 84.4 % (float 58.4 / 83.9 %). On the
1.6.0 test pictures the file loses 0.7 point of top-1 and 0.2 of top-5 to the float model (v4: 1.0 / 0.6). Then,
as v4.1: the int8 grams head fitted on its own int8 features with the one-food dishes weighted more, a new
embedding space and thresholds, the grams formula fitted on the file.

**Not food — the rule.** The `_not_food` shift is the largest whose **validation food rejection is ≤ v4.1's
(0.92 %)**. Swept in steps of 1/16 on the val logits of the file exported with v4.1's bias (−1.55): +0.1875, val
0.88 % of the food pictures rejected, 57.3 % of the non-food ones caught (+0.25: 0.97 %). The model's bias was then
raised by 3 steps of the logits' int8 output scale, **0.06473** (3 × 0.06473 = 0.1942: bias −1.55 → −1.3558), so that
the int8 logit moves by whole steps. Every logit of the file sits on that one grid and the food logits are
bit-identical, so any shift above 2 and up to 3 steps (0.129-0.194, +0.1875 among them) gives the same top-1 (a tie
goes to the food, as in the app); checked: the +0.1875 sweep and the exported file give the same top-1 on every val
picture and every picture of the three test sets (on val the `_not_food` logit moved 3 steps for 99.7 % of the
pictures, 4 for 0.1 % by rounding, less for 0.2 % at the bottom of the int8 range). Why food rejection and not the
catch rate (v4.1's rule): val has only 255 non-food pictures, so its catch rate moves by about ±3 points by chance,
while the food rejection is measured on ~12 000 pictures. The value was chosen on validation only; the test numbers
below are those of this shift. (For information, not used: one step less, +0.125, would give 0.95 % / 62.5 % on the
1.6.0 test pictures.)

Tried for v5 and **not used** (all on the same test pictures as below):
- 5 more epochs at the eval size (320 px) from v4's float model: worse in float (59.2 / 83.8 vs 59.6 / 84.2).
- A retrain (v5c: 8 more epochs from v4) with 1 628 more Commons photos for 17 weak classes (cream cheese, cupcake,
  tripe stew, dulce de leche, Danish pastry, custard, chicken soup, pork chop, apple strudel, garlic bread, hot
  chocolate, focaccia, baked potato, lemonade, brioche, falafel, baked beans; near-duplicates of test / val pictures
  dropped, at most 15 per uploader and 1 x the class's pictures), 286 more Open Images "no food" table / kitchen
  photos and without 188 "no food" photos that show drinks (`classes_config.py` has new full-text / depicts
  searches for 16 of the 17; baked beans already had them): those 17 classes +4.5 points of top-1, but the rest
  −0.5; 58.5 / 83.5 % on the 1.6.0 test pictures. With the same not-food rule as v5 (val food rejection ≤ 0.92 %)
  it catches 58.0 % of the non-food test pictures (v5 64.9 %) and calls 2.0 % of the drink photos not food (v5
  3.2 %).

These two were judged on the test pictures, so **the v5 test figures are mildly optimistic** (the pick among the
candidates saw them). The validation pictures give the same pick between v5 and v5c: on v4's 12 171 val pictures
(all of them in v5c's val too) top-1 / top-5 58.8 / 84.0 % vs 58.3 / 83.8 % (the 17 classes, 270 pictures: 28.9 /
65.2 vs 26.3 / 67.0; the rest 59.5 / 84.4 vs 59.0 / 84.2), and at the same not-food rule v5 catches 57.3 % of the
non-food val pictures, v5c 54.1 %. (The 320-px fine-tune has no comparable validation run.)

## Classifier results (the shipped int8 file, the app's preprocessing at 320 px)

Every file measured with the same code on the same pictures (`calibrate_tflite.py` + the report of
`runs/v5/cls5bf/calib`; v3's file run on the v4 test with its 351 outputs placed in the v4 order). v5 = the shipped
file; the per-group and per-class numbers below are v4's (v5 differs little).

| Test set | Pictures | **v5 int8** top-1 / top-5 | v4.1 int8 | v3 int8 | 1.6.0 model |
|---|---|---|---|---|---|
| **1.6.0 test pictures** (same photos and labels) | 15 763 | **58.9 / 84.0 %** | 58.5 / 83.6 % | 57.9 / 83.0 % | 56.4 / 81.7 % |
| — Open Images photos | 8 220 | 58.7 / 85.8 % | 58.3 / 85.1 % | 58.2 / 85.1 % | 55.7 / 82.9 % |
| — Commons photos | 4 391 | 53.1 / 76.5 % | 52.7 / 76.2 % | 51.8 / 74.8 % | 50.9 / 74.1 % |
| — MyFoodRepo item crops (phone photos) | 1 236 | 57.0 / 83.0 % | 56.5 / 83.2 % | 56.3 / 84.2 % | 57.1 / 84.2 % |
| — Open Images box crops | 1 916 | 74.1 / 94.5 % | 74.3 / 94.3 % | 71.6 / 92.0 % | 71.2 / 92.2 % |
| — Spanish / southern European classes | 2 993 | 54.7 / 83.2 % | 55.1 / 82.8 % | 54.5 / 81.6 % | 54.1 / 81.2 % |
| 1.5.0 test photos (1.5.0 model: 50.5 / 77.3) | 10 157 | 57.5 / 83.3 % | 57.0 / 82.8 % | 56.7 / 82.5 % | 54.3 / 80.5 % |
| v4 test (incl. the 17 new classes) | 16 765 | 58.3 / 83.6 % | 58.0 / 83.2 % | 55.7 / 80.2 % | — |
| — the 351 classes v3 also has | 16 253 | 58.6 / 83.8 % | 58.3 / 83.4 % | 57.5 / 82.7 % | — |
| — the 17 new classes (real photos) | 512 | 48.0 / 78.1 % | 48.0 / 78.7 % | — | — |
| — SNAPMe phone photos | 44 | 56.8 / 86.4 % | 59.1 / 84.1 % | 54.5 / 81.8 % | — |

Per food group (1.6.0 test pictures, top-1 / top-5; v3 top-1 in brackets): fast food 67.5 / 90.0 (67.1) · fruit
67.8 / 85.4 (66.7) · vegetables 67.4 / 86.2 (68.0) · fish 65.3 / 86.4 (65.3) · snacks 61.1 / 83.2 (58.6) · eggs
60.1 / 85.1 (59.3) · legumes 56.9 / 81.2 (59.1) · sweets 56.4 / 83.4 (56.3) · drinks 55.5 / 85.7 (53.6) · dishes
53.0 / 82.8 (51.9) · meat 49.4 / 80.2 (49.6) · fats & nuts 46.7 / 70.9 (42.9) · grains 43.7 / 78.3 (39.6) · sauces
43.4 / 74.0 (47.0) · dairy 40.8 / 69.1 (41.5).

Per class (1.6.0 test pictures): median top-5 83 % (v3 82 %); 80 classes ≥ 90 % top-5 (v3 75), 3 below 50 % (v3
4). Some Spanish ones (top-1 / top-5): suckling pig 83 / 88, paella 80 / 94, coffee with milk 80 / 98, flan
76 / 90, cured ham 64 / 92, octopus 64 / 73, breaded cutlet 63 / 83, lentils 60 / 84, croquettes 57 / 78,
bocadillo 53 / 94, churros 50 / 75, bean stew 49 / 80, gazpacho 47 / 88, calamari 40 / 72, Spanish omelette
35 / 87, chorizo 34 / 81, fried fish 30 / 74, sangria 22 / 59, custard (natillas) 19 / 42.

New classes (v4 test; 20-61 real photos each, so rough): kumquat 80 / 95, roscón 76 / 90, deviled eggs 64 / 80,
pistachios 61 / 77, kale 59 / 82, celery 58 / 92, white asparagus 58 / 79, French onion soup 50 / 80, minestrone
48 / 71, arepa 41 / 68, cocido 40 / 88, polenta 39 / 69, horchata 34 / 78, sobrasada 29 / 71, cider 20 / 65,
moussaka 19 / 73, arancini 16 / 88.

Worst by top-1 (1.6.0 test pictures, top-1 / top-5): goat cheese 0 / 100 (2 test pictures), brown rice 0 / 83,
cream cheese 8 / 56, cupcake 10 / 71, tripe stew 12 / 69, dulce de leche 12 / 71, Danish pastry 13 / 73,
mozzarella 14 / 44, quinoa 14 / 71, mayonnaise 16 / 62, hazelnuts 18 / 53, bread 18 / 63, custard 19 / 42. Main
confusions: doughnut → bagel 30, sandwich → baguette sandwich 22, courgette → cucumber 21, bread → wholemeal
bread 15, not food → orange 15, grapefruit → lemon 14, chorizo → sausages 14, baguette sandwich → sandwich 14,
baguette sandwich → hamburger 14, beer → not food 14.

**Not food.** v5: the rule in "v5" (validation food rejection ≤ v4.1's). On the 1.6.0 test pictures `_not_food` wins
on **64.9 %** of the non-food pictures and on **1.10 %** of the food pictures (v4.1: 63.2 % / 1.03 %; v4
69.1 % / 1.7 %; v3 69.1 % / 1.1 %; 1.6.0 71.6 % / 1.8 %); on the v4 test 64.9 % / 1.07 % (v4.1 63.2 % / 0.98 %).
Drink photos called not food: 3.2 % (v4.1 3.0 %). All of these: each file's logits from `calibrate_tflite.py` on the
same pictures, top-1 = the highest logit with a tie going to the lower index (a food), as the app does; v4.1's card
rounded the same count to 63.2 % / 1.0 %. (The first v5 card said v4.1 63.7 % / 1.05 %, v5 1.11 %: a quick count that
sorted the logits without a tie rule, and int8 logits tie often.) v4.1's own rule (chosen on its val to match v3's
trade-off there: the lowest food rejection that still catches at least 59.2 %) gave −1.55 for v4.1.
The float model sends ~1.8 % of pictures to a point where all 640 head units are 0 (the output is then the
classifier's bias, in which `_not_food` wins); most of them are food photos the teacher still recognises. Fine-tuning only the head removed that point but not the errors (the backbone's
features of those photos look like non-food ones), so it is not used; full int8 blurs it (as in v3, whose float
model rejected 3.2 % of the food pictures and its int8 file 1.1 %).

**Calibration** (`calibrate_tflite.py`, on the exported file itself): temperature **T = 0.70** (fitted on val;
expected calibration error on the v4 test 0.173 → 0.048 for v5); `min_confidence` 0.05 (1 % of the food test
pictures have a best food probability under 0.064).

## Detector

Same weights as 1.6.0: YOLO11n from COCO, one class ("food item"), 30 epochs at 320 px on MyFoodRepo (every
food segmented; sauces and toppings on another food give no box) + Open Images food boxes (the most specific box,
no "container" boxes, 1-12 items) + 3 000 no-food photos, every photo stretched to a square as the app does (108 k
training, 3.9 k val, 9.5 k test photos). App rules in the json: NMS 0.5, score ≥ 0.25, boxes shorter than 6 % of
the photo dropped, a box holding ≥ 2 other boxes (each ≥ 80 % inside) dropped, at most 6 items (details: the 1.6.0
version of this card in git history). What changed is the export:

- The 1.6.0 int8 detector lost its scores because Ultralytics concatenates the decoded boxes (pixels, 0-320) with
  the scores (0-1) in one tensor before our export split them: one int8 scale for both rounded every score to ~0
  or 1.25. v3's export (`export_detector.py`) normalises the boxes and never puts them in the same tensor as the
  scores.
- Shipped as **dynamic-range int8** (int8 weights, float activations): the same results as fp16 at half the size.
  Full int8 works now but loses 3 points of box F1.

MyFoodRepo test (phone meal photos), threshold 0.25, no container rule — box precision / recall (IoU ≥ 0.5) and
how often the app picks the right flow:

| Photos | fp16 (1.6.0) | **dynamic-range int8 (shipped)** | full int8 |
|---|---|---|---|
| 1 item (569) | P 0.86, R 0.96, single flow 89 % | P 0.86, R 0.96, 89 % | P 0.82, R 0.96, 85 % |
| 2-3 items (260) | P 0.82, R 0.59, multi flow 53 % | P 0.82, R 0.59, 53 % | P 0.76, R 0.56, 54 % |
| 4+ items (167) | P 0.81, R 0.31, multi flow 63 % | P 0.81, R 0.31, 63 % | P 0.75, R 0.30, 65 % |
| box F1 / right flow (all) | 0.666 / 75.4 % | **0.666 / 75.3 %** | 0.637 / 73.3 % |
| size | 5.33 MB | **2.81 MB** | 2.89 MB |

Open Images test: box F1 0.636 (fp16), 0.637 (dynamic-range), 0.609 (full int8). On a plate of 3 foods used for
the emulator timing, the full-int8 detector found 2, the other two found 3.

**Pile vote (1.9.0, `pile_vote` in the json; measured for 1.9.1).** With ≥ `min_items` (2) items, the plate is
shown as one food when the whole photo's first class is a food with p ≥ `min_whole_confidence` that no item's first
class names (a pile of arancini each misread as croquettes). The app's flow replayed offline with the shipped files
(detector, the app's crops, classifier at T = 0.70, the vote's rule; `D:/FoodML/scripts/v191/pile_eval.py`), share
of the photos that reach the plate flow (≥ 2 items) and get merged, on validation-type photos:

| Photos in the plate flow | 0.6 | **0.7 (shipped)** | 0.8 | 0.9 |
|---|---|---|---|---|
| Nutrition5k plates of several foods (non-test dishes, ≥ 2 ingredients of ≥ 10 %), 663: a merge is wrong | 3.0 % | 1.1 % | 0.5 % | 0.2 % |
| MyFoodRepo plates of several annotated foods (the detector's validation photos), 230 | 4.3 % | 2.6 % | 1.3 % | 0.4 % |
| Nutrition5k plates of one food (≥ 90 % one ingredient: piles), 191 | 3.7 % | 2.1 % | 1.0 % | 0.5 % |
| MyFoodRepo one food in ≥ 2 pieces, 13 | 0 % | 0 % | 0 % | 0 % |
| Classifier validation photos (one labelled food), 3 394: merged into that food | 3.7 % | 2.9 % | 2.2 % | 1.5 % |
| — merged into another food | 1.9 % | 1.2 % | 0.8 % | 0.2 % |

The vote rarely fires, and no threshold separates piles from plates of several foods: both rates fall together.
Looked at one by one, nearly every merge of a Nutrition5k cafeteria plate is wrong (an apple, corn and cherry
tomatoes → tomato), about half of the MyFoodRepo ones are acceptable (bread with its jam, a salad with its
tomatoes) and some are the case it was made for (two dried apricots read as brownie and hamburger → dried fruit;
dumplings read as mayonnaise). Kept at **0.7**: 0.8 would halve the wrong merges of plates of several foods and lose
a quarter to a half of the right ones (merges into the photo's own food: 71 % of them at 0.7, 73 % at 0.8); "Split into N
foods" undoes a merge in one tap. (Nutrition5k test dishes, not used: several foods 0.8 %, one food 5.4 % merged
at 0.7.)

## Grams estimate

Same method and contract as 1.6.0 (`grams.py`, `grams_contract.md`): a linear head on the classifier's pooled
features gives `y` = log grams; trained on Nutrition5k so that the photo's estimate matches the weighed dish mass
(single flow: the whole photo; multi flow: the sum of the items' estimates, with the detector's rules and the
container rule as in the app); every dish is also shown "closer" (the central 65 % of the photo) with the same
mass. The app computes `ln est = b0 + b_model·y + b_portion·ln(portion) + b_share·ln(share)`, clamps it around
the catalog portion and to 5-1 500 g, rounds to 5 g. Only the json values changed. Portions: the app's catalog
(`foods.tsv`, with the 368 visual foods of v4).

**What int8 changed.** A head fitted on the float model's features does not survive the int8 file: its 640
weights share one int8 scale (the first v3 head, with one weight of 9.1 and a median of 0.045, lost 42 % of its
weights to rounding) and the int8 network's features are not the float ones. Measured on the exported file
itself, that head's plate error was **39 %** although PyTorch said 28 %. So the shipped head is fitted on **the
int8 file's own features** (read from a debug export that also outputs them; `grams.py tflite --with-features`,
`fit --tflite-features`) with every weight within ±0.5, so that the rounding costs nothing, and the app formula
and its clamp are then fitted on the shipped file's own `log_grams` (`grams.py tflite` + `fit --tflite`).

**v4.1** fits the head the same way but with the one-food dishes weighted more in its loss (`--item-weight 1`: the
crop of one food found alone, which the loss did not use before; `--pieces-weight 2`: the plates that are pieces of
one food), the weights and the ridge strength chosen on the **validation dishes** (15 % of the training dishes;
val, plates / one food alone / pieces: 24.7 / 26.9 / 33.5 % before, 24.5 / 25.8 / 27.8 % after; the test was not
used). App formula on the v4.1 file: **b0 0.852, b_model 0.838, b_portion 0.015, b_share 0.352, clamp 0.1-4 × the
catalog portion** (the fit's own choice was 0.1-3, which wins only on the "closer" view; on the validation
dishes 4 is better for one food alone, 25.0 vs 25.8 %, and all plates, 24.3 vs 24.7 %, the same for pieces, and a
higher cap under-reports big real portions less; v4: b0 0.952, b_model 0.835, b_portion −0.004, b_share 0.347, clamp 0.1-4; v3: b0 0.341,
b_model 0.882, b_portion 0.074, b_share 0.343, clamp 0.1-6; the lower bound stays ≥ 0.1 because the app ignores a
clamp starting at 0). The logits and the embedding of the file are bit-identical with and without this head.

**v5** (the shipped file): the same recipe on its own int8 features (one-food dishes weighted, ridge strength on
the validation dishes). App formula on the v5 file in 1.9.0 (1.9.1's: below): **b0 −0.293, b_model 0.989, b_portion 0.088, b_share 0.234,
clamp 0.1-4 × the catalog portion** (as v4.1's; the fit's own pick was 0.1-3: on the validation dishes 4 is better
for all plates, 24.1 vs 24.4 %, worse for one food alone, 30.0 vs 29.3 %, and pieces, 35.3 vs 34.9 %, all within
the noise, and 4 under-reports big portions less). Validation dishes, v5 / v4.1: all plates 24.1 / 24.3 %, whole
photo 23.5 / 24.8 %. The json also carries `floor` (fraction 0.5 of the portion for 14 soups; the app's rule).

Nutrition5k test dishes (506; official split), median absolute % error of the suggested amount (share within
±25 %), **measured on the shipped int8 file** (detector boxes, top-1 food and `log_grams` as the app gets them):

| | v5 (1.9.0 json) | v4.1 | v4 | v3 | 1.6.0 | Catalog default portion of the recognised food | A constant (median mass) | ± (1 s.e.) |
|---|---|---|---|---|---|---|---|---|
| Plate, whole photo (single flow), 338 | 32.6 % (40 %) | 31.9 % (40 %) | 32.3 % | 30.4 % | 33.1 % | 58.0 % (22 %) | 58.9 % | ±2 |
| Plate, item crops (multi flow), 168 | 27.3 % (46 %) | 23.0 % (54 %) | 22.8 % | 25.6 % | 26.3 % | 61.3 % (21 %) | 42.3 % | ±2.5 |
| Plate, all, 506 | 31.1 % (42 %) | 28.5 % (44 %) | 28.0 % | 28.2 % | 29.2 % | 59.0 % (22 %) | 50.6 % | ±1.5 |
| Item: one food found alone, its crop, 132 | 32.0 % (40 %) | 29.1 % (44 %) | 32.0 % | 28.3 % | 27.0 % | 68.6 % (23 %) | 138 % | ±3 |
| Item: one food in pieces, summed, 35 | 36.4 % (34 %) | 45.7 % (37 %) | 43.3 % | 36.2 % | 30.9 % | 238 % (0 %) | 146 % | ±8 |
| Plate, all, camera nearer (central 65 %) | 33.7 % (38 %) | 32.0 % (42 %) | 33.0 % | 33.3 % | 31.7 % | 65.6 % (18 %) | 50.6 % | ±1.5 |

(± = a rough standard error of each MdAPE, about 1.2 × MdAPE / √n; differences between columns smaller than that
are noise.) So the estimate still halves the error of the default portion. v5's test numbers are worse than
v4.1's on the plates (all plates 31.1 vs 28.5 %, about 1.7 standard errors; plates of several foods 27.3 vs 23.0 %)
and on one food alone (32.0 vs 29.1 %), better on the pieces of one food (36.4 vs 45.7 %), although on the
validation dishes the two files are level (all plates 24.1 vs 24.3 %): the head is refitted for every new int8
file, and this one generalises less well to the test dishes. A suggestion the user confirms, as before. Nutrition5k is still the only data with weighed food we can use
(MyFoodRepo has no weights), which
limits what a better head can learn. **Limits**: one cafeteria, one rig, overhead photos, Californian dishes; on
phone photos the error will be higher (no ground truth to measure it). It is a suggestion the user confirms.

**1.9.1: the app formula refitted, same file (json `fortia-food-5.1`).** The validation dishes showed what the test
showed: v5's `log_grams` are as good as v4.1's on a whole photo but worse on item crops, and the 1.9.0 formula,
fitted on the validation plates only (two thirds of them whole photos), followed the whole photos. The tflite (and
its embedding space) stays; only the json's coefficients changed. Recipes compared by 20 repeats of a 5-fold
cross-validation over the validation dishes (each fold scored with the app's whole formula: soup floor, clamps, 5 g
rounding; `D:/FoodML/scripts/v191`), the choice declared beforehand: the lowest mean of all plates, plates of several
foods and one food alone. Fitted on the **training + validation dishes** (the head's `y` is in-sample on the training
dishes, but four coefficients on 5 510 plates, both views, vary far less than on 826: the 1.9.0 recipe's b0 moved
by ±0.5 between folds, this one by ±0.07), **plates of several foods weighted 2 and the crop of a one-food dish
found alone 1** (`grams.py fit --formula-parts train,val --formula-weights multi=2,item1=1`). **Clamp 0.1-4** × the
portion, as in 1.9.0: on the cross-validation 0.1-4 and 0.1-6 tie (26.42 vs 26.36 %), and 6 would let a small
dense food grow to six portions (walnuts 150 g, about 1 060 kcal; butter 60 g; chocolate 120 g), so the clamp was
set by the tie and that safety argument, not by the test; a higher lower bound is worse everywhere. Both jsons were
measured on the test dishes: the first 1.9.1 commit's clamp 0.1-6 (all plates 29.1 %) and this clamp 0.1-4 (29.4 %);
going back to 4 went against the test.
Cross-validated on the validation dishes, 1.9.0 recipe → 1.9.1 (clamp 0.1-4 both): all plates 25.4 → 24.2 %, whole
photo 24.5 → 23.4 %, several foods 27.2 → 26.0 %, one food alone 31.6 → 29.1 %, pieces 33.3 → 34.4 % (22 dishes),
camera nearer 31.2 → 30.2 %. New formula: **b0 0.3615, b_model 0.9258, b_portion 0.0204, b_share 0.3253, clamp
0.1-4**; the soups' floor (0.5) is kept.

Nutrition5k test dishes, measured once with the final json, every file through the app's whole formula (its json's
floor, both clamps, 5 g rounding; the table above leaves out the floor, the grams clamp and the rounding), median
absolute % error (share within ±25 %):

| | **v5, 1.9.1 json** | v5, 1.9.0 json | v4.1 | v3 (1.8.0) | ± (1 s.e.) |
|---|---|---|---|---|---|
| Plate, whole photo, 338 | **30.5 %** (41 %) | 32.1 % (41 %) | 31.2 % (40 %) | 30.7 % (42 %) | ±2 |
| Plate, item crops, 168 | **26.8 %** (46 %) | 26.7 % (45 %) | 23.1 % (55 %) | 25.2 % (49 %) | ±2.5 |
| Plate, all, 506 | **29.4 %** (43 %) | 30.5 % (42 %) | 28.9 % (45 %) | 28.0 % (44 %) | ±1.5 |
| Item: one food found alone, 132 | **31.7 %** (42 %) | 30.8 % (41 %) | 29.4 % (44 %) | 29.6 % (43 %) | ±3.5 |
| Item: one food in pieces, 35 | **33.3 %** (31 %) | 40.0 % (31 %) | 46.3 % (40 %) | 35.1 % (40 %) | ±8 |
| Plate, all, camera nearer | **32.3 %** (40 %) | 33.2 % (38 %) | 31.9 % (41 %) | 33.5 % (38 %) | ±1.5 |

(Measured the way of the table above: all plates 29.4 % vs 1.9.0's 31.1 %, several foods 25.9 vs 27.3 %, one food
alone 32.0 vs 32.0 %.) So the refit recovers part of v5's gap to v3 / v4.1 on the plates (all plates 29.4 vs
28.0 / 28.9 %, within one standard error now) and on the pieces of one food, not on one food alone (within the
noise of 132 dishes either way). The rest is the file's own `log_grams` on item crops; closing it needs a new head
in the tflite, hence a new embedding space.

## Image embedding ("products you already scanned")

The classifier's third output: the spatial maximum of its last convolution's ReLU output (960 values), from its
own run on the **whole photo stretched** to 320 × 320; the app L2-normalises it and compares by cosine with the
stored embeddings of the user's barcode products' Open Food Facts front photos (contract: the handoff's
`embedding_contract.md`). It costs no extra file; separate small ImageNet models were not better on this task
(and cost 2.5-9 MB).

Test (`off_retrieval.py`, `embed_tflite.py`, `embed_eval.py`): 2 095 popular Open Food Facts products; for 892 of
them the query is one contributor's raw upload and the stored photo is the front selected from another upload
(evaluation only; the photos are not redistributed). The shipped int8 file:

| Products the user scanned | 10 | 30 | 100 | 300 | 1 000 |
|---|---|---|---|---|---|
| recall@1, v4 | 86.0 % | 78.8 % | 69.3 % | 59.2 % | 47.9 % |
| recall@5, v4 | 97.2 % | 91.8 % | 85.2 % | 78.2 % | 67.4 % |
| recall@1, v3 | 85.4 % | 78.2 % | 68.4 % | 57.9 % | 46.2 % |

(1.6.0 classifier: 78.6 / 71.1 / 61.9 / 53.9 / 44.6 % recall@1.) Accept rule in the json, chosen as v3's (the most
matches with ≥ 95 % of them right, ≤ 5 % false matches of unscanned products and ≤ 1 % of meal photos, at 30 and
100 products): **threshold 0.61, margin 0.09** — at 30 products, 47 % of the photos of a scanned product are
matched, 97.9 % of them to the right product; 4.5 % of photos of an unscanned product and 0.09 % of meal photos
match something (at 100 products: 40 %, 97.5 %, 5.0 %, 0.15 %; v3's rule 0.67 / 0.075 at 30: 45 %, 98.5 %, 3.2 %,
0.04 %). Most wrong matches are a sibling package
(another size or flavour of the same brand line). `suggest_threshold` 0.55: up to 3 suggestions when there is no
match (85 % of the photos of a scanned product get some at 30 products). `space` of v4.1: `fortia-food-4.1-int8-2026-11-06` (v4.1's embedding output is bit-identical to v4's, so the
thresholds and the numbers above hold for both).

**v5** (the shipped file; new weights, so a new space and thresholds by the same criteria): recall@1 86.4 / 79.0 /
70.0 / 59.6 / 47.3 % at 10 / 30 / 100 / 300 / 1 000 products (recall@5 97.2 / 92.5 / 85.4 / 78.5 / 68.4 %). Accept
rule **threshold 0.60, margin 0.10**: at 30 products 48 % of the photos of a scanned product are matched, 97.9 %
of them right, 4.6 % of photos of an unscanned product and 0.11 % of meal photos match something (at 100: 36 %,
96.9 %, 4.7 %, 0.11 %); `suggest_threshold` 0.54. `space`: **`fortia-food-5-int8-2026-11-07`** (embeddings of any
other model are recomputed; the app's test ties the file's SHA-256 to it).

## Export and runtime

See the README for the commands. Classifier: ONNX (opset 17; the grams head and the embedding as extra outputs)
→ onnx2tf → TFLite full int8, float32 input and outputs: logits (index 0), `log_grams` (1), `embedding` (2).
Detector: ONNX → onnx2tf → a tf.function adding the NMS → TFLite with int8 weights.

The int8 file is not a copy of the float model: on 200 test pictures with the same input tensors its top-1
agrees with the float checkpoint on 78 % (same accuracy: borderline pictures move both ways), its embedding has a
median cosine of 0.90 to the float one, and its `log_grams` needed a head fitted on its own int8 features (see
"Grams estimate"). That is why the results, calibration, embedding and grams numbers above are measured on the
exported file itself, with the app's preprocessing.

**Timing.** This PC (Ryzen 7 3700X, LiteRT XNNPACK, 4 threads): classifier 12.7 ms per picture (1.6.0 fp16:
23 ms), detector 14 ms; v4's classifier 11.6 ms against v3's 11.3 ms in the same run (same network, same size).
Emulator (x86-64 AVD `Play_Screens` on this PC, debug build, LiteRT 1.4.2, 4 threads; 12 MP photos decoded by the
app to 1 280 px; times from the app's log: detection + every classifier run, the photo decode and the comparison
with scanned products excluded; cold = first photo after the app was started; the emulator's own noise is 2-4 ×).
v4 and v3 were measured in the same session (2026-11-06, the same debug code with either model):

| Files | Total size | One food, cold / warm | Plate of 3 foods, cold / warm |
|---|---|---|---|
| **v4 int8 classifier + dynamic-range int8 detector (v4.1 and v5, shipped, have the identical layers)** | **11.77 MB** | 0.91 s / 0.31-0.49 s | 1.11 s / 0.62-0.68 s |
| v3 int8 classifier + the same detector, same session | 11.76 MB | 0.86 s / 0.49 s | 1.15 s / 0.74-0.76 s |

Earlier measurements (v3, 2026-11-05, an earlier build; the difference with the rows above is mostly the
emulator's noise):

| Files | Total size | One food, cold / warm | Plate of 3 foods, cold / warm |
|---|---|---|---|
| int8 classifier + dynamic-range int8 detector (1.8.0) | 11.76 MB | 0.74 s / 0.26-0.29 s | 0.96 s / 0.68-0.71 s |
| int8 classifier + full-int8 detector | 11.84 MB | 0.83 s / 0.29-0.34 s | 0.85 s / 0.54-0.58 s (found 2 of 3) |
| int8 classifier + fp16 detector (1.6.0's) | 14.28 MB | 0.69 s / 0.26-0.30 s | 0.81 s / 0.64-0.72 s |
| 1.6.0 (fp16 + fp16), earlier measurement | 23.0 MB | — | 1.49 s / 1.05 s |

Model time per run on the emulator: classifier 46-101 ms, detector 22-120 ms (all three detector files alike
within the noise). Most of a cold run is the app's first image preparation (0.4-0.6 s), not the models.

## Known limitations and biases

- **Label noise** as before (Open Images rank heuristic, Commons categories, file names and full-text hits,
  MyFoodRepo's Swiss food ontology and SNAPMe's food records mapped to our classes by rule). Test labels carry the
  same noise; the not-food and consistency filters remove some of it from the new Commons photos only.
- **Where the photos come from.** Flickr (2005-2015), Commons, MyFoodRepo (Swiss volunteers' phone photos,
  mostly home meals) and a few hundred SNAPMe phone photos (US home meals). Spanish dishes still have few photos
  (several could not become classes).
- **Synthetic pictures** (10 classes, 14-33 % of their training pictures) may teach the look of the generator
  more than of real dishes; those classes were tested on real photos only, and the rarest ones are still weak
  (moussaka 19 %, arancini 16 % top-1).
- **Few test pictures** for the new classes (20-61 each; their per-class numbers are rough).
- **"Not food" on food photos**: 1.1 % of food test pictures (v3 1.1 %), mostly drinks and food in a wider scene;
  35 % of the non-food photos still get food suggestions (the user picks or searches).
- **Look-alikes** (doughnut/bagel, citrus fruits, sandwich types, plain/sauced pasta, cheeses, nuts by kind).
- **Detector** misses about 4 in 10 foods on plates with 2-3 foods and most small extras on busy breakfast
  tables; 6 items at most.
- **Grams**: see above; the estimate is for the food's typical density (ml shown for drinks).
- **Embedding**: packages that look alike (sizes and flavours of one brand line), plain packages, photos of the
  back, strong glare, a small package in a big scene.
