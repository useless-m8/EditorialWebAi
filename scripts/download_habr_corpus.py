import json
import re
from pathlib import Path
from datasets import load_dataset

TARGET_COUNT = 15_000
OUTPUT_PATH = Path(__file__).resolve().parent.parent / "ai-service" / "data" / "raw" / "public_corpus.jsonl"

IMG_MARKDOWN_RE = re.compile(r"!\[[^\]]*\]\([^)]+\)")
IMG_HTML_RE = re.compile(r"<img\b", re.IGNORECASE)


def main():
    OUTPUT_PATH.parent.mkdir(parents=True, exist_ok=True)

    try:
        ds = load_dataset("volosati/habr", split="train", streaming=True)
    except Exception:
        ds = load_dataset("MECHUK/habr", split="train", streaming=True)

    written = 0
    with OUTPUT_PATH.open("w", encoding="utf-8") as f:
        for row in ds:
            if row.get("language") != "ru":
                continue

            title = (row.get("title") or "").strip()
            text_md = (row.get("text_markdown") or "").strip()
            text_html = row.get("text_html") or ""

            if len(title) < 5 or len(text_md) < 150:
                continue

            stats = row.get("statistics") or {}
            likes = int(stats.get("votesCountPlus") or 0)
            dislikes = int(stats.get("votesCountMinus") or 0)
            comments = int(stats.get("commentsCount") or 0)

            images_count = len(IMG_MARKDOWN_RE.findall(text_md))
            if images_count == 0 and text_html:
                images_count = len(IMG_HTML_RE.findall(text_html))

            # Обрезаем слишком длинные простыни кода, чтобы файл не раздувался
            content_clean = text_md[:12000]

            record = {
                "title": title,
                "content": content_clean,
                "hasCover": images_count > 0,
                "imagesCount": images_count,
                "likes": likes,
                "dislikes": dislikes,
                "comments": comments,
                "approvalLabel": None,
            }
            f.write(json.dumps(record, ensure_ascii=False) + "\n")
            written += 1

            if written % 1000 == 0:
                print(f"Downloaded {written}/{TARGET_COUNT} articles...")
            if written >= TARGET_COUNT:
                break

    print(f"Done! Saved {written} articles to {OUTPUT_PATH}")


if __name__ == "__main__":
    main()