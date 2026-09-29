#!/usr/bin/env bash
set -euo pipefail

project_root="$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)"
asset_root="$project_root/android/app/src/main/assets/design"

mkdir -p "$asset_root/frames" "$asset_root/stickers" "$asset_root/fonts"

frame_sources=(
  "Marcos/Boda/23922c48-ff8c-4d02-9ac2-ab4bbae51755.png"
  "Marcos/Boda/30a11338-5b54-4cff-9426-659a9093e81f.png"
  "Marcos/Boda/3e717267-277f-4dce-82b6-81246384b10e.png"
  "Marcos/Boda/8463cc59-0627-4399-a7a8-298f9909faf3.png"
  "Marcos/Boda/9c2c1792-f2c2-45a3-b63a-bb35f621f081.png"
  "Marcos/Boda/b1dbeafa-fb6d-4e88-ad7b-0c04ac03f378.png"
  "Marcos/Boda/f71ee540-d543-4c58-a557-d662e2b6726c.png"
  "Marcos/xv anos/5d8f7b39-d7f5-4bf9-a37e-34562b90b921.png"
  "Marcos/xv anos/95760ca2-abaf-45c1-a209-2dbe4c8bb66c.png"
)

for index in "${!frame_sources[@]}"; do
  source_path="${frame_sources[$index]}"
  category="boda"
  category_index=$((index + 1))
  if (( index >= 7 )); then
    category="xv"
    category_index=$((index - 6))
  fi
  magick "$project_root/$source_path" -resize '1080x1920>' -define webp:lossless=true \
    "$asset_root/frames/frame_${category}_$(printf '%02d' "$category_index").webp"
done

sticker_index=1
while IFS= read -r source_path; do
  magick "$source_path" -resize '640x640>' -define webp:lossless=true \
    "$asset_root/stickers/sticker_fiesta_$(printf '%02d' "$sticker_index").webp"
  sticker_index=$((sticker_index + 1))
done < <(find "$project_root/stikers" -type f -iname '*.png' | sort)

for archive in "$project_root"/fuentes/*.zip; do
  font_entry="$(unzip -Z1 "$archive" | awk 'BEGIN { IGNORECASE=1 } /\.(ttf|otf)$/ { print; exit }')"
  if [[ -z "$font_entry" ]]; then
    continue
  fi
  archive_name="$(basename "$archive" .zip)"
  extension="${font_entry##*.}"
  extension="${extension,,}"
  unzip -p "$archive" "$font_entry" > "$asset_root/fonts/${archive_name}.${extension}"
done

echo "Imported $(find "$asset_root/frames" -type f | wc -l) frames, $(find "$asset_root/stickers" -type f | wc -l) stickers and $(find "$asset_root/fonts" -type f | wc -l) fonts."
