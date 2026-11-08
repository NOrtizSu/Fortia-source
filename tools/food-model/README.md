# Food recognition models (Comida tab)

Our own on-device models for the Comida tab, run on the phone with LiteRT (TensorFlow Lite); the photo never
leaves the device. Since 1.9.0 the classifier is v5 (v4's network quantised again; 1.8.0 shipped v3) and the detector v3 (since 1.8.0; 1.6.0
shipped v2; the scripts marked v3 / v4 below):

- **Classifier** `food_model.tflite` + `food_model.json`: a photo (or one item's crop) → the visual food classes
  in `classes.csv` (368 foods + `_not_food`, the same list as `classes_v4.csv`; v3's 351 are `classes_v3.csv`, 1.6.0's
  329 `classes_v2.csv`);
  the app shows the top 5 and the user always confirms. A second output, `log_grams`, is the **grams suggestion**
  (contract: `grams_contract.md` in the handoff, summarised below); the third, `embedding`, is the **image
  embedding** that matches a photo of a package with the Open Food Facts photos of the products the user already
  scanned (`embedding_contract.md`). Full int8 since v3.
- **Detector** `food_detector.tflite` + `food_detector.json`: class-agnostic "food item" boxes, with decoding and
  NMS inside the graph, so a plate with several foods becomes several items, each cropped and classified.
- Results and limits: [MODEL_CARD.md](MODEL_CARD.md). Sources and licences: `docs/third-party/food-model/`.

Nothing here is needed to build the app: the asset files are committed. These scripts rebuild them.

## Files

| File | What it does |
|---|---|
| `classes_config.py` | Candidate classes: id, names, group, Open Images labels, Commons categories, rank (370 candidates in v2). |
| `classes.csv` / `classes_v4.csv` / `classes_v3.csv` / `classes_v2.csv` / `classes_v1.csv` | The shipped class list in output order (= v4, with `status` kept/new) / v3's / the 1.6.0 list / the 1.5.0 list. |
| `oi_label_stats.py` | Counts human-verified positive Open Images labels and how often each co-occurs with a food label. |
| `select_classes.py` | `--oi`: gives each Open Images photo one class (highest rank wins, ties dropped) and picks `_not_food` photos. |
| `fetch_open_images.py` | Downloads those photos (bucket, else Flickr thumbnail), short side 320 px, with licence metadata; photos already on disk first. |
| `fetch_wikimedia.py` | `--plan`: walks the Commons categories (API, cached), keeps free licences (v3: + file-name searches; v4: + full-text and "depicts" searches with Wikidata names, robot policy); `--download`: thumbnails. |
| `wikidata_dishes.py` | v4: each candidate's Wikidata item and its names in several languages (CC0), for the Commons searches. |
| `snapme.py` | v4: SNAPMe (USDA-ARS, CC BY-SA 4.0) phone photos whose food record maps to one of our classes (single-food meals). |
| `synth.py` | v4: synthetic training photos for the rarest dishes (FLUX.2 [klein] 4B, Apache-2.0), with their prompts and seeds. |
| `oi_boxes.py` | Keeps the human-drawn Open Images boxes of the boxable food/drink classes. |
| `frb_index.py` | Indexes MyFoodRepo / Food Recognition Benchmark 2022 (polygons → one row per food item with its box). |
| `frb_map.py` | MyFoodRepo classes → our class ids. |
| `food_items.py` | What one "food item" is (toppings give no box; Open Images leaf/container rules), the app's square crop, the SSD mirror helper. |
| `fetch_nutrition5k.py` | Nutrition5k overhead photos + metadata (grams head). |
| `build_detector_data.py` | `select` / `download` / `build`: the detector's YOLO dataset (photos stretched to a square, as the app does). |
| `train_detector.py` | Fine-tunes Ultralytics YOLO11n (one class) and evaluates it the app's way (precision/recall by item count); also on the exported TFLite. |
| `export_detector.py` | `onnx` + `tflite`: boxes/scores as separate tensors, NMS (TFLite builtin) in the graph, `food_detector.json`. |
| `compare_group_rules.py` | Compares the container rules (a box around a pile plus its pieces) on the detector's val/test photos. |
| `quant_debug.py` | TensorFlow's quantization debugger on the classifier; selective int8 (layers kept in float). |
| `time_pipeline.py` | CPU timing of detector + one classifier run per item, as the app does. |
| `build_dataset.py` | v1 dataset (kept for the hashing and the v1 rules). |
| `build_dataset_v2.py` | v2 dataset: the v1 photos (same split and label) + new photos + item crops (MyFoodRepo items, Open Images boxes), near-duplicates merged, splits, classes ≥ 150 training photos, `food_classes_v2.csv`. |
| `build_dataset_v3.py` | v3 dataset: the v2 pictures (same split and label) + photos and crops of the v3 classes (Open Images, Commons categories and file-name search behind a `_not_food` check, MyFoodRepo crops), `test_v2.csv` (the 1.6.0 test pictures, comparable), `food_classes_v3.csv`. v4 (the same script on dataset_v3): `--nf-scores` (teacher not-food and class-consistency filter), `--extra-csv` (SNAPMe; synthetic = train only, at most a third), `--topup-classes`, `--min-test`, `--new-class-test`. |
| `make_crops.py` | (Re)makes a dataset's item crops from its csv files (same rule and names as `build_dataset_v2.py`). |
| `teacher.py` | v3 distillation teacher: SigLIP 2 features of 4 stored views per training picture (+ the 1.6.0 classifier's predictions on the same views), a linear probe, their average → `train_teacher_logits.npy` for `train.py --teacher`. v4: ViT-L/16 encoder, `notfood` / `score` (p(not food) and class consistency of new pictures), `merge`. |
| `quant_sim.py` | Simulates TFLite full int8 in PyTorch (finds what breaks) and the exact re-parametrisation that fixes it (`smooth_streams`: residual streams, head, inside every block). |
| `qat.py` | Quantisation-aware fine-tuning (fake int8 as TFLite does it, distillation from the float model) after the re-parametrisation; the result exports to full int8 with `export.py`. |
| `off_retrieval.py` | The "products you already scanned" test set: Open Food Facts products with two front photos from different contributors (evaluation only). |
| `embed_eval.py` | Which embedding retrieves packages best (taps, pooling, preprocessing, separate ImageNet models); recall@k and the accept rule (`--rule`). |
| `embed_tflite.py` | The exported model's embedding on that set, exactly as the app computes it (for `embed_eval.py --rule`). |
| `mirror_photos.py` | Copies photo folders to an SSD in on-disk order (the work disk is a hard disk). |
| `pack.py` | Packs the train/val photos into one file each (`--reuse` copies an earlier pack's photos). |
| `static_pad.py` | Makes TF-style "SAME" padding static (v1 EfficientNet-Lite) so the model exports cleanly. |
| `train.py` | Fine-tuning on the GPU (mixed precision, EMA, progressive resizing, per-group learning rates). |
| `drop_classes.py` | Final touches on a checkpoint: cut a class's output row, shift the `_not_food` logit. |
| `evaluate.py` | Test metrics (also on the v1 test photos), per group / class, confusions, `_not_food`, temperature, `min_confidence`. |
| `grams.py` | `features` + `fit`: the grams head on the classifier's features, calibrated on Nutrition5k; MdAPE vs the default portion. v3: `--int8-head` (weights an int8 file keeps), `tflite` + `fit --tflite` (the app formula on the exported file's own outputs). |
| `export.py` | `onnx` (PyTorch venv; `--grams-head` adds the `log_grams` output) and `tflite` (export venv, onnx2tf); writes the assets. |
| `parity.py` | Runs every TFLite variant on the test set with the app's preprocessing and compares with PyTorch. |
| `calibrate_tflite.py` | v3: calibrates the exported file itself (`_not_food` balance, temperature, `min_confidence`) and gives its accuracy on every test set. |
| `write_attribution.py` | Writes `docs/third-party/food-model/` (pictures, detector photos, Nutrition5k dishes, per-source counts). |

## Reproduce end to end (Windows, NVIDIA GPU)

Work directory outside the repo (datasets, venvs and checkpoints never go into git): `D:\FoodML`; the photos
used for training are mirrored to an SSD (`E:\FoodML_ssd`, set `FOODML_MIRROR`, see `food_items.py`) because
random reads of small files on the hard disk were far too slow.

```sh
# 1. two virtualenvs (TensorFlow and PyTorch pin different protobuf versions)
python -m venv D:/FoodML/venv
D:/FoodML/venv/Scripts/python -m pip install torch==2.11.0 torchvision==0.26.0 --index-url https://download.pytorch.org/whl/cu128
D:/FoodML/venv/Scripts/python -m pip install -r tools/food-model/requirements.txt
python -m venv D:/FoodML/venv_tf
D:/FoodML/venv_tf/Scripts/python -m pip install -r tools/food-model/requirements-export.txt
export YOLO_OFFLINE=1 HF_HOME=D:/FoodML/hf
export FOODML_MIRROR="D:/FoodML/images=E:/FoodML_ssd/images;D:/FoodML/dl/frb/x=E:/FoodML_ssd/frb_x"

# 2. data (v1 steps as in 1.5.0, with the v2 class list): Open Images metadata into D:/FoodML/data/oi_meta,
#    box CSVs (v6/oidv6-train-annotations-bbox.csv, v5/validation-, v5/test-annotations-bbox.csv,
#    v7/oidv7-class-descriptions-boxable.csv) into D:/FoodML/data/oi_boxes; the MyFoodRepo tar
#    (Dataset Ninja copy) extracted to D:/FoodML/dl/frb/x
cd tools/food-model
PY=D:/FoodML/venv/Scripts/python
$PY oi_label_stats.py --work D:/FoodML
$PY select_classes.py --work D:/FoodML --oi
$PY fetch_open_images.py --work D:/FoodML --cap 1500
$PY fetch_wikimedia.py --work D:/FoodML                 # plan (API, cached) + thumbnails
$PY oi_boxes.py --work D:/FoodML
$PY frb_index.py --work D:/FoodML
$PY fetch_nutrition5k.py --work D:/FoodML
$PY build_detector_data.py select --work D:/FoodML
$PY build_detector_data.py download --work D:/FoodML
$PY mirror_photos.py D:/FoodML/images/oi E:/FoodML_ssd/images/oi D:/FoodML/images/oi_box E:/FoodML_ssd/images/oi_box \
    D:/FoodML/images/wm E:/FoodML_ssd/images/wm             # + the MyFoodRepo images to E:/FoodML_ssd/frb_x

# 3. detector
$PY build_detector_data.py build --work D:/FoodML --out-root E:/FoodML_ssd/det --size 384 --not-food 3000 --only-fast
$PY train_detector.py --data E:/FoodML_ssd/det/data.yaml --name det1 --model yolo11n.pt --epochs 30 --imgsz 320 \
    --batch 64 --workers 4
$PY export_detector.py onnx --weights D:/FoodML/runs/det/det1/weights/best.pt --out D:/FoodML/runs/det/det1/export \
    --size 320 --calib-dir E:/FoodML_ssd/det/images/val
D:/FoodML/venv_tf/Scripts/python export_detector.py tflite --out D:/FoodML/runs/det/det1/export --variant fp16 \
    --score-threshold <chosen> --no-pile-vote --assets ../../app/src/main/assets/food   # no pile_vote before 1.9.0
D:/FoodML/venv_tf/Scripts/python train_detector.py --eval-only --data E:/FoodML_ssd/det/data.yaml \
    --tflite ../../app/src/main/assets/food/food_detector.tflite --out D:/FoodML/runs/det/det1/app_eval_tflite.json

# 4. classifier
$PY build_dataset_v2.py --work D:/FoodML --crop-root E:/FoodML_ssd/images --out D:/FoodML/dataset_v2 \
    --out-classes classes.csv --handoff food_classes_v2.csv
cp D:/FoodML/dataset_v2/*.csv E:/FoodML_ssd/dataset_v2/
$PY pack.py --work E:/FoodML_ssd --dataset dataset_v2 --short 292 --reuse E:/FoodML_ssd/dataset_v1   # v1 pack copy
$PY train.py --work E:/FoodML_ssd --dataset dataset_v2 --runs D:/FoodML/runs --out cls2 \
    --model mobilenetv4_conv_medium.e250_r384_in12k_ft_in1k --size 256 --resize 292 --sizes 224,256 --switch 0.5 \
    --epochs 24 --batch 64 --lr 6e-5 --head-lr 1e-3 --zero-head --wd 0.05 --workers 3 --boost-not-food 3 --resume
# evaluated at 320 px (resize 366): final.pt = best.pt with size 320 / resize 366 and the `_not_food` logit
# shifted by -0.75 (MODEL_CARD)
$PY evaluate.py --work D:/FoodML --data E:/FoodML_ssd/dataset_v2 --runs D:/FoodML/runs --run cls2 --ckpt final.pt \
    --classes classes.csv --tag final
$PY evaluate.py ... --test test_v1.csv --tag final_v1  # the 1.5.0 test photos

# 5. container rule, grams head, export, parity, timing
$PY compare_group_rules.py --data E:/FoodML_ssd/det --weights D:/FoodML/runs/det/det1/weights/best.pt
$PY grams.py features --work D:/FoodML --runs D:/FoodML/runs --run cls2 --ckpt final.pt \
    --detector D:/FoodML/runs/det/det1/weights/best.pt --detector-spec ../../app/src/main/assets/food/food_detector.json
$PY grams.py compare --work D:/FoodML --runs D:/FoodML/runs --run cls2 --classes classes.csv --foods <foods.tsv v2>
$PY grams.py fit --rule drop_container --work D:/FoodML --runs D:/FoodML/runs --run cls2 --classes classes.csv \
    --foods <foods.tsv v2 (portions)>
$PY export.py onnx --work E:/FoodML_ssd --dataset dataset_v2 --runs D:/FoodML/runs --run cls2 --ckpt final.pt \
    --grams-head D:/FoodML/runs/cls2/grams/head.pt
D:/FoodML/venv_tf/Scripts/python export.py tflite --work D:/FoodML --runs D:/FoodML/runs --run cls2 \
    --classes classes.csv --temperature 0.78 --min-confidence 0.05 --variant float16 --grams-floor '' \
    --grams D:/FoodML/runs/cls2/grams/grams.json --name fortia-food-2      # int8: see MODEL_CARD "Export"
#    (--grams-floor '': since 1.9.0 the exporter writes the soups' floor by default; the files before had none)
D:/FoodML/venv_tf/Scripts/python parity.py --work D:/FoodML --data E:/FoodML_ssd/dataset_v2 --runs D:/FoodML/runs \
    --run cls2 --eval-dir eval_final --spec ../../app/src/main/assets/food/food_model.json
D:/FoodML/venv_tf/Scripts/python time_pipeline.py --assets ../../app/src/main/assets/food --photo <a 12 MP photo>
$PY write_attribution.py --work D:/FoodML --dataset dataset_v2 --detector E:/FoodML_ssd/det --nutrition5k
```

Downloads take a few hours; the detector trains in ~3.5 h and the classifier in ~3.5 h on an RTX 2060 SUPER
(both at once, sharing the GPU); the TFLite conversions ~20 min each on the CPU. Results vary slightly between
runs; the Commons data changes over time.

### v3 (1.8.0): new classes, distillation, full int8, image embedding

```sh
# 6. data for the v3 candidates (classes_config.py: categories + `search:` file-name searches)
$PY select_classes.py --work D:/FoodML --oi
$PY fetch_open_images.py --work D:/FoodML --cap 1500 --classes <the v3 candidate ids, comma-separated>
$PY fetch_wikimedia.py --work D:/FoodML --plan && $PY fetch_wikimedia.py --work D:/FoodML --download
$PY make_crops.py --work D:/FoodML --dataset D:/FoodML/dataset_v2          # v2's crops, if the SSD copy is gone
$PY build_dataset_v3.py --work D:/FoodML --v2 D:/FoodML/dataset_v2 --out D:/FoodML/dataset_v3 \
    --crop-root E:/FoodML_ssd/images --out-classes classes_v3.csv --handoff food_classes_v3.csv \
    --filter-ckpt D:/FoodML/runs/cls2/final.pt --max-not-food 0.4
cp D:/FoodML/dataset_v3/*.csv E:/FoodML_ssd/dataset_v3/
$PY pack.py --work E:/FoodML_ssd --dataset dataset_v3 --short 320

# 7. teacher (SigLIP 2 linear probe + the 1.6.0 classifier) on 4 stored views per training picture
OLD="--old-ckpt D:/FoodML/runs/cls2/best.pt --old-classes classes_v2.csv --classes classes_v3.csv"
$PY teacher.py features --data E:/FoodML_ssd/dataset_v3 --out E:/FoodML_ssd/teacher_v3 --split train --views 4 $OLD
$PY teacher.py features --data E:/FoodML_ssd/dataset_v3 --out E:/FoodML_ssd/teacher_v3 --split val $OLD   # and test
$PY teacher.py probe --data E:/FoodML_ssd/dataset_v3 --out E:/FoodML_ssd/teacher_v3 --epochs 8 --old-weight 0.3

# 8. classifier v3: warm start from v2, head narrowed to 640 units, distillation
$PY train.py --work E:/FoodML_ssd --dataset dataset_v3 --runs D:/FoodML/runs/v3 --out cls3 \
    --model mobilenetv4_conv_medium.e250_r384_in12k_ft_in1k --size 288 --resize 329 --sizes 256,288 --switch 0.5 \
    --epochs 12 --batch 64 --lr 4e-5 --head-lr 5e-4 --wd 0.05 --warmup 0.5 --workers 3 --boost-not-food 3 \
    --init D:/FoodML/runs/cls2/best.pt --init-classes classes_v2.csv --classes classes_v3.csv --head-hidden 640 \
    --teacher E:/FoodML_ssd/teacher_v3 --kd-alpha 0.7 --kd-t 1.0
# eval320.pt = best.pt with size 320 / resize 366; evaluate.py on test.csv, test_v2.csv (1.6.0's), test_v1.csv

# 9. int8: re-parametrisation + quantisation-aware fine-tuning (quant_sim.py shows why); `_not_food` logit −1.0
#    (chosen on the float model's val/test: evaluate.py), the shipped run is `cls3q`
$PY qat.py --ckpt D:/FoodML/runs/v3/cls3/eval320.pt --data E:/FoodML_ssd/dataset_v3 --out D:/FoodML/runs/v3/cls3q/final.pt \
    --steps 1500 --recalib 500 --batch 32 --lr 1e-5 --smooth 0.75 --range-weight 1.0 --workers 3 \
    --cache D:/FoodML/runs/v3/qsim_cache_v3.pt --not-food-shift -1.0
FOODS=<food-db3's app/src/main/assets/food/foods.tsv (portions of the v3 classes)>
$PY grams.py features --work D:/FoodML --runs D:/FoodML/runs/v3 --run cls3q --ckpt final.pt \
    --detector D:/FoodML/runs/det/det1/weights/best.pt --detector-spec ../../app/src/main/assets/food/food_detector.json
$PY grams.py fit --rule drop_container --work D:/FoodML --runs D:/FoodML/runs/v3 --run cls3q \
    --classes classes_v3.csv --foods "$FOODS"          # a first head (float features)
# the int8 network's own features: a debug export with them as a 4th output, converted the same way (never shipped)
$PY export.py onnx --work E:/FoodML_ssd --dataset dataset_v3 --runs D:/FoodML/runs/v3 --run cls3qf --ckpt final.pt \
    --grams-head D:/FoodML/runs/v3/cls3q/grams/head.pt --embedding --features-output --calib 500   # cls3qf = a copy
(cd D:/FoodML/runs/v3/cls3qf/export && onnx2tf -i model.onnx -o tflite -oiqt -qt per-channel -cind input calib.npy \
    "[[[[0.485, 0.456, 0.406]]]]" "[[[[0.229, 0.224, 0.225]]]]" -n)          # the conversion export.py tflite runs
D:/FoodML/venv_tf/Scripts/python grams.py tflite --with-features --work D:/FoodML --runs D:/FoodML/runs/v3 \
    --run cls3qf --tflite D:/FoodML/runs/v3/cls3qf/export/tflite/model_integer_quant.tflite \
    --spec <a v3 food_model.json> --detector-spec ../../app/src/main/assets/food/food_detector.json
cp D:/FoodML/runs/v3/cls3qf/grams/tflite.npz D:/FoodML/runs/v3/cls3q/grams/
# the head fitted on those int8 features, its weights within ±0.5 so that the file's one int8 scale suits them
# all (the float-fitted head lost 42 % of its weights to rounding and the int8 features differ from the float ones:
# its estimate measured on the int8 file was 39 % off per plate instead of 28 %)
$PY grams.py fit --tflite-features --int8-head --head-max 0.5 --rule drop_container --work D:/FoodML \
    --runs D:/FoodML/runs/v3 --run cls3q --classes classes_v3.csv --foods "$FOODS"
$PY export.py onnx --work E:/FoodML_ssd --dataset dataset_v3 --runs D:/FoodML/runs/v3 --run cls3q --ckpt final.pt \
    --grams-head D:/FoodML/runs/v3/cls3q/grams/head.pt --embedding --calib 500
D:/FoodML/venv_tf/Scripts/python export.py tflite --work D:/FoodML --runs D:/FoodML/runs/v3 --run cls3q \
    --classes classes_v3.csv --variant integer_quant --temperature 1.0 --min-confidence 0.05 --grams-floor '' \
    --grams D:/FoodML/runs/v3/cls3q/grams/grams.json --name fortia-food-3 --strip --assets <staging dir>
# the app formula and its clamp fitted on what the int8 file itself outputs (its log_grams and top-5)
D:/FoodML/venv_tf/Scripts/python grams.py tflite --work D:/FoodML --runs D:/FoodML/runs/v3 --run cls3q \
    --tflite <staging dir>/food_model.tflite --spec <staging dir>/food_model.json \
    --detector-spec ../../app/src/main/assets/food/food_detector.json
$PY grams.py fit --tflite yes --rule drop_container --work D:/FoodML --runs D:/FoodML/runs/v3 --run cls3q \
    --classes classes_v3.csv --foods "$FOODS"            # -> grams/grams.json (the head in the file is kept)
D:/FoodML/venv_tf/Scripts/python calibrate_tflite.py --model <staging dir>/food_model.tflite \
    --spec <staging dir>/food_model.json --data E:/FoodML_ssd/dataset_v3 --out D:/FoodML/runs/v3/cls3q/calib --shift 0
D:/FoodML/venv_tf/Scripts/python embed_tflite.py --model <staging dir>/food_model.tflite \
    --out D:/FoodML/runs/v3/embed_eval/emb_v3_int8.npz
$PY embed_eval.py --rule D:/FoodML/runs/v3/embed_eval/emb_v3_int8.npz   # recall@k, accept rule -> embedding_contract.md
# the same file again (--skip-convert) with the calibrated temperature / min_confidence and the embedding block
D:/FoodML/venv_tf/Scripts/python export.py tflite --skip-convert --work D:/FoodML --runs D:/FoodML/runs/v3 --run cls3q \
    --classes classes_v3.csv --variant integer_quant --temperature <T> --min-confidence <m> \
    --grams D:/FoodML/runs/v3/cls3q/grams/grams.json --embedding-spec <json: dim, space, match> --name fortia-food-3 \
    --strip --grams-floor '' --assets ../../app/src/main/assets/food      # 1.8.0 had no floor (see step 5)
cp classes_v3.csv classes.csv

# 10. detector: the 1.6.0 weights exported again (boxes no longer share a tensor with the scores); shipped: dynint8
#     (1.9.0: the same command also writes the pile_vote block; --no-pile-vote gives the 1.8.0 json)
$PY export_detector.py onnx --weights D:/FoodML/runs/det/det1/weights/best.pt --out D:/FoodML/runs/v3/det_int8 \
    --size 320 --calib-dir E:/FoodML_ssd/det/images/val
D:/FoodML/venv_tf/Scripts/python export_detector.py tflite --out D:/FoodML/runs/v3/det_int8 --variant dynint8 \
    --score-threshold 0.25 --strip --name fortia-food-detector-1 --notes "<what changed>" \
    --assets ../../app/src/main/assets/food
```

### v4 (1.9.0): more dishes, ViT-L teacher, SNAPMe, synthetic top-up, longer QAT

The detector is v3's. The classifier is trained again from v3 with 17 more classes (`classes_v4.csv`); every new
source was recorded in `docs/third-party/food-model/` before it was downloaded.

```sh
# 11. stronger teacher on the v3 pictures: SigLIP 2 ViT-L/16 + the v3 classifier (4 views); its food / not-food probe
ENC=vit_large_patch16_siglip_256.v2_webli
OLD3="--old-ckpt D:/FoodML/runs/v3/cls3/eval320.pt --old-classes classes_v3.csv --old-size 320"
$PY teacher.py features --data E:/FoodML_ssd/dataset_v3 --out E:/FoodML_ssd/teacher_v4L --split train --views 4 \
    --encoder $ENC --batch 32 $OLD3 --classes classes_v3.csv          # and --split val / test
$PY teacher.py notfood --data E:/FoodML_ssd/dataset_v3 --out E:/FoodML_ssd/teacher_v4L
# 12. Commons, deeper: Wikidata items and names in several languages of each candidate (classes_config.py), then
#     full-text and "depicts" (P180) searches next to the categories, under the robot policy (1 API request at a
#     time, < 5/s; at most 2 parallel thumbnail downloads)
$PY wikidata_dishes.py --classes <candidate ids> --out D:/FoodML/wm/wikidata.json
$PY fetch_wikimedia.py --work D:/FoodML --plan
$PY fetch_wikimedia.py --work D:/FoodML --download --threads 2
# 13. SNAPMe (USDA-ARS, CC BY-SA 4.0): single-food phone photos whose food record maps to one of our classes
$PY snapme.py --root <snapme_db_09Dec2022 folder> --work D:/FoodML --out D:/FoodML/snapme.csv
# 14. p(not food) and class consistency of every new Commons picture (the probe of step 11; references: the trusted
#     pictures of each class), a list made of the Commons candidates + SNAPMe + the base pictures to check
$PY teacher.py score --data E:/FoodML_ssd/dataset_v3 --out E:/FoodML_ssd/teacher_v4L --classes classes_v4.csv \
    --csv <pictures to score> --scores D:/FoodML/runs/v4/nf_scores2.csv
# 15. synthetic top-up for the classes still just short of 150 training pictures (FLUX.2 [klein] 4B with its Qwen3-4B
#     text encoder, both Apache-2.0;
#     NF4 transformer + 8-bit text encoder on 8 GB; train split only, at most a third of a class's training pictures)
HF_HOME=D:/FoodML/hf $PY synth.py --prompts D:/FoodML/runs/v4/synth_prompts.json --work D:/FoodML --out D:/FoodML/synth.csv
# 16. dataset v4: the v3 pictures keep split and label; new classes keep 15 % of their real photos for test (>= 20)
$PY build_dataset_v3.py --work D:/FoodML --v2 D:/FoodML/dataset_v3 --v2-classes classes_v3.csv \
    --out D:/FoodML/dataset_v4 --crop-root E:/FoodML_ssd/images --out-classes classes_v4.csv \
    --handoff food_classes_v4.csv --filter-ckpt D:/FoodML/runs/cls2/final.pt --max-not-food 0.4 \
    --nf-scores D:/FoodML/runs/v4/nf_scores2.csv --nf-max 0.5 --nf-base-classes <the 22 classes v3 added> \
    --topup-classes <v3 classes topped up> --extra-csv D:/FoodML/snapme.csv,D:/FoodML/synth.csv \
    --min-test 20 --new-class-test 0.15
#     then test_v2.csv = the 1.6.0 test pictures again (dataset_v3/test_v2.csv relabelled with classes_v4.csv),
#     copy the csvs to E:/FoodML_ssd/dataset_v4 and pack (pack.py --reuse E:/FoodML_ssd/dataset_v3)
# 17. teacher for v4: features of the new pictures only (a small dataset of them), merged with step 11's, probe
$PY teacher.py merge --data E:/FoodML_ssd/dataset_v4 --out E:/FoodML_ssd/teacher_v4 --classes classes_v4.csv \
    --sources "E:/FoodML_ssd/teacher_v4L|E:/FoodML_ssd/dataset_v3|classes_v3.csv,<new pictures' teacher>|<their dataset>|classes_v4.csv"
$PY teacher.py probe --data E:/FoodML_ssd/dataset_v4 --out E:/FoodML_ssd/teacher_v4 --epochs 8 --old-weight 0.3
# 18. classifier v4: warm start from v3, 24 epochs, mixup on half the batches
$PY train.py --work E:/FoodML_ssd --dataset dataset_v4 --runs D:/FoodML/runs/v4 --out cls4 \
    --model mobilenetv4_conv_medium.e250_r384_in12k_ft_in1k --size 288 --resize 329 --sizes 256,288 --switch 0.33 \
    --epochs 24 --batch 64 --lr 4e-5 --head-lr 4e-4 --wd 0.05 --warmup 0.5 --workers 3 --boost-not-food 3 \
    --init D:/FoodML/runs/v3/cls3/best.pt --init-classes classes_v3.csv --classes classes_v4.csv --head-hidden 640 \
    --teacher E:/FoodML_ssd/teacher_v4 --kd-alpha 0.8 --kd-t 1.0 --mixup 0.2 --mixup-prob 0.5
# 19. as v3 (step 9) with run cls4: 320-px checkpoint, float evaluation, `_not_food` shift (-1.25: the largest
#     keeping food called "not food" on val <= 2 %), then QAT longer than v3's (1 500 steps left the file 2.2 points
#     under the float model)
$PY qat.py --ckpt D:/FoodML/runs/v4/cls4/eval320.pt --data E:/FoodML_ssd/dataset_v4 --out D:/FoodML/runs/v4/cls4/qat.pt \
    --steps 4000 --recalib 500 --batch 32 --lr 2e-5 --smooth 0.75 --range-weight 1.0 --cache D:/FoodML/runs/v4/qsim_cache_v4.pt
#     then the int8 grams head, export, calibration, embedding rule and app formula exactly as step 9 (run cls4q,
#     dataset_v4, classes_v4.csv, --name fortia-food-4, --grams-floor '': v4 had no floor); final json:
#     --temperature 0.7 --min-confidence 0.05
# 20. v4.1: the same QAT checkpoint, `_not_food` bias at -1.55 (chosen on the exported file's val logits:
#     v3's val trade-off) and the int8 grams head refitted with the one-food dishes weighted more (weights chosen on
#     the validation dishes); run cls4r, exported as in step 9 with --name fortia-food-4.1, --grams-floor '' (no
#     floor in v4.1) and a new embedding space
$PY D:/FoodML/scripts/v3/set_shift.py D:/FoodML/runs/v4/cls4r qat final -1.55      # cls4r/qat.pt = cls4q/qat.pt
$PY grams.py fit --tflite-features --int8-head --head-max 0.5 --item-weight 1 --pieces-weight 2 --rule drop_container \
    --work D:/FoodML --runs D:/FoodML/runs/v4 --run <copy of cls4qf's grams> --classes classes_v4.csv --foods "$FOODS"
# 21. v5 (shipped, 1.9.0): v4's float model quantised again with a longer QAT (6 000 steps)
V5=D:/FoodML/runs/v5
$PY qat.py --ckpt D:/FoodML/runs/v4/cls4/eval320.pt --data E:/FoodML_ssd/dataset_v4 --out $V5/cls5b/qat.pt \
    --steps 6000 --recalib 500 --batch 32 --lr 2e-5 --smooth 0.75 --range-weight 1.0 --cache D:/FoodML/runs/v4/qsim_cache_v4.pt
#     run cls5bq = cls5b's qat.pt with v4.1's bias -1.55: the int8 grams head exactly as step 20 (--item-weight 1
#     --pieces-weight 2), exported to a staging dir (--name fortia-food-5b), calibrate_tflite.py -> cls5bq/calib
cp $V5/cls5b/qat.pt $V5/cls5bq/qat.pt
$PY D:/FoodML/scripts/v3/set_shift.py $V5/cls5bq qat final -1.55
#     `_not_food`: the largest shift (steps of 1/16 on cls5bq/calib/val_logits.npy) whose val food rejection is
#     <= v4.1's 0.92 % = +0.1875, applied as 3 steps of the logits' int8 output scale 0.06473 (the same decisions):
#     bias -1.55 + 0.1942 = -1.3558. Run cls5bf = the same qat.pt and cls5bq's grams head with that bias
mkdir -p $V5/cls5bf/grams
cp $V5/cls5b/qat.pt $V5/cls5bf/qat.pt
cp $V5/cls5bq/grams/head.pt $V5/cls5bq/grams/features.npz $V5/cls5bf/grams/
$PY D:/FoodML/scripts/v3/set_shift.py $V5/cls5bf qat final -1.3558
$PY export.py onnx --work E:/FoodML_ssd --dataset dataset_v4 --runs $V5 --run cls5bf --ckpt final.pt \
    --grams-head $V5/cls5bf/grams/head.pt --embedding --calib 500
D:/FoodML/venv_tf/Scripts/python export.py tflite --work D:/FoodML --runs $V5 --run cls5bf --classes classes_v4.csv \
    --variant integer_quant --temperature 1.0 --min-confidence 0.05 --grams $V5/cls5bq/grams/grams.json \
    --embedding-spec D:/FoodML/runs/v4/emb_v41/embedding_spec.json --name fortia-food-5 --strip \
    --assets $V5/cls5bf/stage
#     calibration (T = 0.70), embedding rule (-> emb_v5/embedding_spec.json: space fortia-food-5-int8-2026-11-07,
#     threshold 0.60 / margin 0.10 / suggest 0.54) and grams.py tflite on the staged file as step 9, then the app
#     formula with the clamp chosen on the validation dishes (run cls5bf_c4 = a copy of cls5bf/grams' features.npz
#     and tflite.npz)
$PY grams.py fit --tflite yes --rule drop_container --work D:/FoodML --runs $V5 --run cls5bf_c4 \
    --classes classes_v4.csv --foods "$FOODS" --clamp 0.1,4
#     the final json (the staged tflite again: --skip-convert; grams.floor from grams_floor.json, the --grams-floor
#     default)
D:/FoodML/venv_tf/Scripts/python export.py tflite --skip-convert --work D:/FoodML --runs $V5 --run cls5bf \
    --classes classes_v4.csv --variant integer_quant --temperature 0.7 --min-confidence 0.05 \
    --grams $V5/cls5bf_c4/grams/grams.json --embedding-spec $V5/emb_v5/embedding_spec.json --name fortia-food-5 \
    --strip --notes "<model.notes of the shipped json>" --assets ../../app/src/main/assets/food
cp classes_v4.csv classes.csv
# 22. 1.9.1: the same tflite, only the app formula refitted: on the training + validation dishes, the plates of
#     several foods weighted 2 and the crop of a one-food dish found alone 1 (recipe chosen by 20 x 5-fold
#     cross-validation on the validation dishes, MODEL_CARD "Grams estimate"), clamp 0.1-4 as before (a tie with
#     0.1-6 there, and 4 caps small dense foods); run cls5bf_g191 = a copy of cls5bf_c4/grams' features.npz and
#     tflite.npz; the json is named fortia-food-5.1 (same file and embedding space)
$PY grams.py fit --tflite yes --rule drop_container --work D:/FoodML --runs D:/FoodML/runs/v191 --run cls5bf_g191 \
    --classes classes_v4.csv --foods "$FOODS" --clamp 0.1,4 --formula-parts train,val --formula-weights multi=2,item1=1
D:/FoodML/venv_tf/Scripts/python export.py tflite --skip-convert --work D:/FoodML --runs $V5 --run cls5bf \
    --classes classes_v4.csv --variant integer_quant --temperature 0.7 --min-confidence 0.05 \
    --grams D:/FoodML/runs/v191/cls5bf_g191/grams/grams.json --embedding-spec $V5/emb_v5/embedding_spec.json \
    --name fortia-food-5.1 --strip --notes "<model.notes of the shipped json>" --assets ../../app/src/main/assets/food
# the authors of the Commons pictures whose file page has no machine-readable one (1.9.1: Artist / Attribution, else
# the page's wikitext: an author / photographer field or phrase, the Flickr review, the original wiki's uploader or
# upload log, the first uploader of an own work; a crop or derivative: its parent file's author, one hop; else a
# Credit that is a name; else none), then the manifests
$PY fetch_wikimedia.py --work D:/FoodML --authors D:/FoodML/dataset_v4/attribution.csv
$PY write_attribution.py --work D:/FoodML --dataset dataset_v4 --nutrition5k --synthetic D:/FoodML/synth.csv
```

## Contracts (what the app reads)

`food_model.json` (version 3; version 2 = the same without `embedding`):

- `labels`: class ids in output order; the last one is `_not_food` (also in `not_food_label`). Every other
  label is a food id with `visual` = 1 in `app/src/main/assets/food/foods.tsv`.
- `input`: `[1, 320, 320, 3]` float32, NHWC, RGB. Decode the photo upright (EXIF), resize so the **short side is
  366** (bilinear, antialiased), **centre-crop 320 × 320**, scale to 0..1, then `(x − mean) / std` with the
  ImageNet **mean (0.485, 0.456, 0.406)** and **std (0.229, 0.224, 0.225)** — all of it read from the json.
- `output`: the logits `[1, N]` (index in `output.index`; also the output with N values). Probabilities =
  `softmax(logits / temperature)`; `min_confidence` as in v1.
- `grams`: the second output `log_grams` `[1, 1]` and the app formula
  `ln est = b0 + b_model·y + b_portion·ln(portion) + b_share·ln(share)`, clamped and rounded; `enabled` false =
  use the catalog portion (see the handoff's `grams_contract.md`). `grams.floor` `{fraction, labels}`: the listed
  foods (soups: the model sees too little in a bowl) get at least `fraction` × their portion. `export.py tflite`
  writes it from `--grams-floor` (default `grams_floor.json`: 0.5 for 14 soups; `--grams-floor ''` = the floor of
  the `--grams` json, else none) and refuses, before writing anything, a fraction outside (0, 1] or a label the model
  does not have (the app would drop the floor without a word).
- `embedding`: the third output `[1, 960]` (index in `embedding.output.index`), computed in its own run on the
  **whole photo stretched** to 320 × 320 (then the same 0..1 and mean/std), L2-normalised by the app and matched by
  cosine with `match.threshold` / `margin` / `suggest_threshold`; embeddings of another `space` are recomputed
  (the handoff's `embedding_contract.md`).
- Full int8 inside, float32 input and outputs (the app's code is unchanged).

`food_detector.json` (version 1): input `[1, 320, 320, 3]` float32 RGB 0..1, the **whole photo stretched**;
outputs boxes `[1, 10, 4]` (ymin, xmin, ymax, xmax normalised to the photo), scores `[1, 10]`, count `[1]` (their
indices in `outputs.*.index`); the app keeps scores ≥ `score_threshold`, drops boxes shorter than `min_box_side`,
applies `group_suppression` (a box holding ≥ 2 other boxes is dropped), keeps at most `max_items`, and crops
each item as a square with `crop.margin` (see `detector_contract.md`). `pile_vote` `{enabled, min_items,
min_whole_confidence}`: with ≥ `min_items` items, a whole photo recognised as one food with p ≥
`min_whole_confidence` that no item's top-1 names is offered as one food (a pile of arancini, nuts…).
`export_detector.py tflite` writes it by default (`--pile-min-items 2 --pile-min-whole-confidence 0.7`; refused
unless ≥ 2 and in (0, 1]); `--no-pile-vote` leaves it out (the app then lists the items one by one). Its defaults
are the shipped json's values (dynamic-range int8, `score_threshold` 0.25, name `fortia-food-detector-1`); step 10
is the whole command (`--strip`, `--notes`; `trained` is the export date).

## Notes

- Open Images labels are human-verified but multi-label; `rank` in `classes_config.py` decides (a specific dish
  beats a generic one). Photos with two labels of the same rank are left out.
- MobileNetV4 loses its pretrained features with the v1 recipe (AdamW 3e-4 on everything, random head: the first
  gradients are ~1 000× the usual); the backbone needs ~6e-5 with a zero-initialised head at 1e-3.
- `onnx2tf` misplaces the padding of a standalone NCHW `Pad` op, so `export.py` folds those pads into the
  following convolution; `parity.py` checks the result against PyTorch.
- int8 (MODEL_CARD "Export"): 1.6.0 shipped fp16 because full int8 lost 16 points of top-1 (a few huge channels
  in the residual streams under per-tensor int8) and the int8 detector lost its scores (pixel boxes and scores in
  one tensor). v3 re-parametrises the classifier exactly (`quant_sim.py`), fine-tunes it with fake int8 and a
  penalty that keeps the float activations inside their int8 ranges (`qat.py`: the converter re-measures the
  float min/max), and exports the detector with normalised boxes in their own tensor; the detector ships with
  dynamic-range int8 (int8 weights, float activations: the fp16 accuracy at half the size).
- On Windows every DataLoader worker maps the CUDA libraries (~1.5 GB of commit each): few worker processes with
  threads inside.
