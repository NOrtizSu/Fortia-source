# SPDX-License-Identifier: AGPL-3.0-or-later
"""v4: synthetic training photos for the dishes that real sources leave just short of 150 training pictures.

Generator: FLUX.2 [klein] 4B (Black Forest Labs, Apache-2.0, not gated; https://huggingface.co/black-forest-labs/FLUX.2-klein-4B;
its text encoder in the same repository is Qwen3-4B, Alibaba Qwen team, Apache-2.0),
4 steps, 512 x 512, fp16 (the RTX 2060 SUPER has no bf16; checked: no black or NaN images). The prompts describe the
dish (the model may not know its name) and vary the vessel, the angle, the place and the light, like phone photos.
Every image is listed with its prompt and seed; build_dataset_v3.py --extra-csv puts them in the training split only
and keeps them at most a third of a class's training pictures (validation and test stay real photos).

--prompts json: {class: {"n": how many, "dish": ["description", ...]}}
-> <work>/images/synth/<class>/<i>.jpg (short side 320) and --out csv (build_dataset_v3.py --extra-csv columns +
   prompt, seed, model).

usage: python synth.py --prompts synth_prompts.json --work D:/FoodML --out D:/FoodML/synth.csv
"""
import argparse
import json
import os
import random
import time

import pandas as pd

MODEL = "black-forest-labs/FLUX.2-klein-4B"
VESSEL = ["a white plate", "a white bowl", "a rustic clay dish", "a dark ceramic plate", "a shallow bowl",
          "a plate with a blue pattern", "a wooden board", "a small serving dish"]
VIEW = ["phone photo from above", "phone photo taken at a 45-degree angle", "close-up phone photo",
        "slightly blurry phone photo", "phone photo from the side"]
PLACE = ["on a kitchen table", "on a restaurant table", "on a bar counter", "on a table on an outdoor terrace",
         "on a wooden table at home", "on a tablecloth", "next to cutlery and a glass"]
LIGHT = ["daylight from a window", "warm indoor light", "harsh flash", "evening restaurant light", "soft light"]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--prompts", required=True)
    ap.add_argument("--work", default="D:/FoodML")
    ap.add_argument("--out", required=True)
    ap.add_argument("--size", type=int, default=512)
    ap.add_argument("--steps", type=int, default=4)
    ap.add_argument("--quant", default="nf4", choices=("nf4", "none"))
    a = ap.parse_args()
    os.environ.setdefault("HF_HOME", os.path.join(a.work, "hf"))
    import numpy as np
    import torch
    from diffusers import Flux2KleinPipeline
    from PIL import Image

    spec = json.load(open(a.prompts, encoding="utf-8"))
    rng = random.Random(0)
    jobs = []
    for cid, s in spec.items():
        for i in range(s["n"]):
            dish = s["dish"][i % len(s["dish"])]
            p = (f"{rng.choice(VIEW)} of {dish}, served in {rng.choice(VESSEL)} {rng.choice(PLACE)}, "
                 f"{rng.choice(LIGHT)}, realistic, natural colours")
            jobs.append((cid, i, p, 1000 + i))
    done = pd.read_csv(a.out) if os.path.exists(a.out) else pd.DataFrame(columns=["path"])
    have = set(done.path)
    # the text encoder (Qwen3 4B, fp16 8 GB) and the transformer (4B) do not fit together in 8 GB: every prompt is
    # encoded first; then the transformer, 4-bit NF4 (bitsandbytes; --quant none = fp16, which spills out of 8 GB
    # and runs ~60 s per image), and the VAE stay on the GPU
    # the fp16 text encoder spills out of 8 GB too (minutes per prompt): 8-bit (bitsandbytes), batches of 8
    from transformers import AutoModelForCausalLM
    from transformers import BitsAndBytesConfig as TBnb
    te = AutoModelForCausalLM.from_pretrained(MODEL, subfolder="text_encoder", torch_dtype=torch.float16,
                                              quantization_config=TBnb(load_in_8bit=True))
    pipe = Flux2KleinPipeline.from_pretrained(MODEL, transformer=None, text_encoder=te, torch_dtype=torch.float16)
    embeds = {}
    todo = list(dict.fromkeys(p for _, _, p, _ in jobs))
    with torch.no_grad():
        for s in range(0, len(todo), 8):
            batch = todo[s:s + 8]
            e = pipe.encode_prompt(batch, device="cuda")[0].to("cpu")
            for p, v in zip(batch, e):
                embeds[p] = v[None]
    pipe.register_modules(text_encoder=None)
    del te
    torch.cuda.empty_cache()
    print("prompts encoded:", len(embeds), flush=True)
    from diffusers import BitsAndBytesConfig, Flux2Transformer2DModel
    q = (BitsAndBytesConfig(load_in_4bit=True, bnb_4bit_quant_type="nf4", bnb_4bit_compute_dtype=torch.float16)
         if a.quant == "nf4" else None)
    tr = Flux2Transformer2DModel.from_pretrained(MODEL, subfolder="transformer", torch_dtype=torch.float16,
                                                 quantization_config=q)
    if q is None:
        tr.to("cuda")
    pipe.register_modules(transformer=tr)
    pipe.vae.to("cuda")
    rows = done.to_dict("records")
    t0 = time.time()
    for k, (cid, i, p, seed) in enumerate(jobs):
        dst = os.path.join(a.work, "images", "synth", cid, f"{i:04d}.jpg")
        if dst in have:
            continue
        os.makedirs(os.path.dirname(dst), exist_ok=True)
        with torch.no_grad():
            im = pipe(prompt_embeds=embeds[p].to("cuda"), height=a.size, width=a.size, guidance_scale=1.0,
                      num_inference_steps=a.steps, generator=torch.Generator("cpu").manual_seed(seed)).images[0]
        arr = np.asarray(im)
        if not np.isfinite(arr).all() or arr.std() < 5:  # black / flat image: fp16 trouble, not kept
            print("bad image", cid, i, flush=True)
            continue
        im.resize((320, 320), Image.BICUBIC).save(dst, "JPEG", quality=90)
        rows.append({"path": dst, "class": cid, "source": "synthetic", "source_id": f"{cid}/{i:04d}",
                     "url": f"https://huggingface.co/{MODEL}", "author": "generated with FLUX.2 [klein] 4B",
                     "licence": "generated image (model: Apache-2.0)", "licence_url": "",
                     "kind": "photo", "group": f"synth/{cid}/{i}", "split": "train", "prompt": p, "seed": seed,
                     "model": MODEL})
        if k % 20 == 0:
            pd.DataFrame(rows).to_csv(a.out, index=False)
            print(f"{k + 1}/{len(jobs)} {cid} {(time.time() - t0) / (k + 1):.1f} s/image", flush=True)
    pd.DataFrame(rows).to_csv(a.out, index=False)
    print("written", len(rows), "images ->", a.out, flush=True)


if __name__ == "__main__":
    main()
