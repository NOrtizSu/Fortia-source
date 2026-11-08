# Food recognition models: sources and licences

The app's food models are Fortia's own (scripts and details: `tools/food-model/`, results and limits:
`tools/food-model/MODEL_CARD.md`). This folder records what they were made from. The training photos are
**not** distributed with the app or the source; only the trained weights are.

| File in `app/src/main/assets/food/` | What |
|---|---|
| `food_model.tflite` (+ `.json`) | the food classifier (368 foods + "not food" since 1.9.0, the v5 file: v4's network trained on the data below, quantised to int8 again; 351 in 1.8.0) with its grams-estimate head and the image-embedding output ("products you already scanned") |
| `food_detector.tflite` (+ `.json`) | the class-agnostic "food item" detector (several foods per photo) |

## Pretrained weights and code

- **Classifier backbone — MobileNetV4-Conv-Medium**, ImageNet-12k pretraining + ImageNet-1k fine-tuning by Ross
  Wightman for **timm** (PyTorch Image Models, https://github.com/huggingface/pytorch-image-models, Apache-2.0),
  `mobilenetv4_conv_medium.e250_r384_in12k_ft_in1k`; the model card
  (https://huggingface.co/timm/mobilenetv4_conv_medium.e250_r384_in12k_ft_in1k) lists the licence as
  **apache-2.0**. Architecture: Qin et al., "MobileNetV4 — Universal Models for the Mobile Ecosystem" (Google,
  2024). Fine-tuned by us; the classifier layer and the grams head are new.
- **Detector — Ultralytics YOLO11n** (https://github.com/ultralytics/ultralytics), code and COCO-pretrained
  weights © Ultralytics, **AGPL-3.0** (the app's own licence). Fine-tuned by us as a one-class "food item"
  detector; box decoding and non-maximum suppression were put inside the TFLite graph by
  `tools/food-model/export_detector.py`.
- The 1.5.0 classifier (EfficientNet-Lite0, Google, Apache-2.0, via timm `tf_efficientnet_lite0.in1k`) is no
  longer shipped; its training photos are all part of the v2 set below.
- **Teacher for the 1.8.0 classifier (training only, not distributed)**: the v3 classifier was trained to also
  match the predictions of a larger model — a linear layer we trained on the image features of **SigLIP 2**
  ViT-B/16 (Google, `vit_base_patch16_siglip_224.v2_webli` via timm, https://huggingface.co/timm/vit_base_patch16_siglip_224.v2_webli,
  licence **apache-2.0**; Tschannen et al., "SigLIP 2", 2025), averaged with our 1.6.0 classifier — on the same
  training pictures below. Only our own MobileNetV4 weights are shipped. The v4 training uses the larger
  **SigLIP 2 ViT-L/16** (`vit_large_patch16_siglip_256.v2_webli`, https://huggingface.co/timm/vit_large_patch16_siglip_256.v2_webli,
  licence **apache-2.0**) the same way, and a food / not-food layer on its features to drop Commons search
  results that are not food (training only, not distributed).
- **Synthetic training photos (v4, training only)**: for the rarest dishes only, images generated with
  **FLUX.2 [klein] 4B** (Black Forest Labs, https://huggingface.co/black-forest-labs/FLUX.2-klein-4B, licence
  **apache-2.0**, not gated; its card allows commercial use; not the non-commercial 9B model; its text encoder,
  included in that repository, is **Qwen3-4B** (Alibaba Qwen team, Apache-2.0)). At most a third
  of a class's training pictures; never used for validation or test; every image is listed with the model,
  prompt and seed in `synthetic.csv.gz`. Generated images are not distributed.
- **Evaluation only (not used for training, not distributed)**: the image embedding ("products you already
  scanned") was measured on front photos of popular products from **Open Food Facts**
  (https://world.openfoodfacts.org, product photos **CC BY-SA 3.0** by their contributors), fetched with
  `tools/food-model/off_retrieval.py`.

## Licence of the model files

- `food_model.tflite` and `food_model.json` (the classifier) are distributed under the **GNU AGPL-3.0**, like the
  rest of the app, and, at your choice, also under **Creative Commons Attribution-ShareAlike 4.0 International**
  (**CC BY-SA 4.0**, https://creativecommons.org/licenses/by-sa/4.0/). Some of the training photos are CC BY-SA
  (from Wikimedia Commons and SNAPMe); the second licence follows the cautious reading of ShareAlike for
  models trained on such photos. To give attribution, name "Fortia food recognizer" and link this folder: its
  lists name every photo, its author, licence and source page (the photos were resized and cropped for training).
  Its base weights (MobileNetV4, timm) are Apache-2.0, which allows both licences.
- `food_detector.tflite` and `food_detector.json` derive from Ultralytics YOLO11n weights (AGPL-3.0) and are
  distributed under the **AGPL-3.0 only**; they were trained on Open Images (CC BY 2.0) and MyFoodRepo (CC BY 4.0)
  photos, none of them CC BY-SA.

## Training data

| Source | Licence | Used for |
|---|---|---|
| **Open Images Dataset V7** (Google LLC), https://storage.googleapis.com/openimages/web/index.html — human-verified image-level labels and human-drawn **boxes** | Images: listed in the dataset as **CC BY 2.0** by their authors on Flickr (every photo's licence URL in the dataset metadata is https://creativecommons.org/licenses/by/2.0/). Annotations (labels and boxes): **CC BY 4.0** (Google LLC). | classifier photos; crops of food boxes (classifier); food boxes (detector) |
| **Wikimedia Commons**, https://commons.wikimedia.org — food categories (1.8.0: also files whose name contains a dish's name, e.g. "patatas bravas", kept only if the 1.6.0 classifier did not call them "not food"; v4: also the Commons full-text search and the files whose structured data "depicts" (P180) the dish's **Wikidata** item, with the dish's names in several languages taken from Wikidata (CC0), every new file checked by the not-food layer above and against the class's other photos) | Only files whose machine-readable licence is **CC0**, **public domain**, **CC BY** or **CC BY-SA** (any version); no NC/ND/fair-use files. Fetched following the Wikimedia robot policy (one API request at a time, under 5 per second; at most 2 parallel thumbnail downloads) | classifier photos (500 px thumbnails through the Commons API) |
| **SNAPMe** (v4), Chin, Larke, Bouzid, Nguyen, Vainberg, Smilowitz, Lemay (USDA-ARS), "SNAPMe: A Benchmark Dataset of Food Photos with Food Records for Evaluation of Computer Vision Algorithms in the Context of Dietary Assessment", Ag Data Commons, DOI 10.15482/USDA.ADC/1528346 (https://agdatacommons.nal.usda.gov/articles/dataset/24856449, file `snapme_db_09Dec2022.tar.gz`, published 2024-02-21) | **CC BY-SA 4.0** (the record's licence, https://creativecommons.org/licenses/by-sa/4.0/) | classifier photos: phone photos of US home meals whose food record maps to one of our classes |
| **MyFoodRepo / AIcrowd Food Recognition Benchmark 2022** (v2.0: 39 962 training + 1 000 validation photos with every food segmented), data from the MyFoodRepo app (Digital Epidemiology Lab, EPFL), Mohanty et al., "The Food Recognition Benchmark: Using Deep Learning to Recognize Food in Images", Frontiers in Nutrition 9:875143 (2022), https://www.aicrowd.com/challenges/food-recognition-benchmark-2022 | **CC BY 4.0** (stated in the paper: "licensed under the Creative Commons CC-BY-4.0 license"). The AIcrowd download needs an account, so the identical public copy of Dataset Ninja (https://datasetninja.com/food-recognition, Supervisely format) was used; its page labels the copy CC0, we follow the original's CC BY 4.0. | item crops (classifier); item boxes from the polygons (detector) |
| **Nutrition5k** (Google), Thames et al., "Nutrition5k: Towards Automatic Nutritional Understanding of Generic Food", CVPR 2021, https://github.com/google-research-datasets/Nutrition5k | **CC BY 4.0** ("We release all Nutrition5k data under the Creative Commons V4.0 license", linking CC BY 4.0) | the grams head: overhead photos (`realsense_overhead/*/rgb.png`) of 3 262 dishes with their weighed mass; no videos, no depth |

Nothing else was used (in particular no Food-101, UEC-Food, ISIA, Food2K or other research-only datasets, and
no Unsplash, Pexels or Pixabay photos, whose terms forbid machine-learning use). Exact
counts per class and source: `sources.csv`; per licence: `licences.csv`.

`images.csv.gz` lists **every** classifier training/validation/test picture (photo or item crop), one row each:

| Column | Meaning |
|---|---|
| `split` | train / val / test |
| `class` | the label it was trained with |
| `source` | `openimages`, `openimages_box` (a crop of one food box), `wikimedia`, `myfoodrepo` (a crop of one segmented food), `snapme` (v4), `synthetic` (v4, training only) |
| `id` | Open Images ImageID (`#xmin,ymin,xmax,ymax`, normalised, for box crops); MyFoodRepo `t`/`v` (training / validation set) + image number + `#x0,y0,x1,y1` in pixels; SNAPMe image file name; synthetic `<class>/<number>` (see `synthetic.csv.gz`); empty for Commons |
| `page` | source page: `flickr:<user>/<photo>` = https://www.flickr.com/photos/<user>/<photo>, `commons:<file>` = https://commons.wikimedia.org/wiki/File:<file>, `frb2022` = https://www.aicrowd.com/challenges/food-recognition-benchmark-2022, `snapme` = https://doi.org/10.15482/USDA.ADC/1528346, `synthetic` = generated (no source page) |
| `author` | author as given by the source ("MyFoodRepo users" for MyFoodRepo, whose photos carry no per-photo author). Commons: the file's machine-readable author (Artist, else Attribution); when the file page has none, the name its text gives (an author or photographer field, "photo by …", the Flickr review's author, the uploader on the wiki it came from, or the uploader of a file marked as their own work), else a Credit that is a name; a crop or derivative gets the author of the file it was made from. An empty author means the file page names no author: the `page` link is then the attribution |
| `licence` | licence of that picture |

`detector_photos.csv.gz` lists the photos the detector was trained and tested on (`split`, `source`, `id`) — all
of them Open Images (licence and author as in `images.csv.gz` / the Open Images metadata) or MyFoodRepo (CC BY 4.0).
`nutrition5k_dishes.csv.gz` lists the Nutrition5k dish ids used for the grams head and its test.
`synthetic.csv.gz` (v4) lists every generated training picture used: class, id, model, seed and prompt.

Photos were resized to at most 320 px (Open Images boxes: 512 px) on the short side for training and are not
redistributed. If you are the author of a photo listed here and want it removed from future trainings, open an
issue at https://github.com/NOrtizSu/Fortia-source.
