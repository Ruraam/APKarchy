#!/usr/bin/env bash
set -Eeuo pipefail

# V1 Mesa Venus guest ICD build (aarch64 Linux). MIT.
# Pinned source - see patches/venus/PROVENANCE.md
MESA_REPO="${MESA_REPO:-https://gitlab.freedesktop.org/mesa/mesa.git}"
MESA_COMMIT="${MESA_COMMIT:-06f9e28304d5d3f109c33535c1c25b9df5769af2}" # mesa-25.3.6
OUT="${1:-out/v1-mesa}"

mkdir -p "$OUT"
WORK="$(mktemp -d)"
cleanup(){ rm -rf "$WORK"; }
trap cleanup EXIT

echo "== clone mesa =="
git clone --filter=blob:none "$MESA_REPO" "$WORK/mesa"
git -C "$WORK/mesa" checkout "$MESA_COMMIT"
echo "MESA_COMMIT=$(git -C "$WORK/mesa" rev-parse HEAD)"

# Apply minimal APKarchy hostlink-vtest transport patch (no DroidX DBX code)
python3 "$PWD/scripts/apply-v1-mesa-hostlink.py" "$WORK/mesa"
echo "MESA_PATCH_APPLIED=apkarchy-vtest-hostlink"

echo "== meson setup =="
# Try modern options first (Mesa 25.x)
if ! meson setup "$WORK/build" "$WORK/mesa" \
  --prefix="$WORK/prefix" \
  -Dbuildtype=release \
  -Dplatforms=wayland \
  -Dgallium-drivers= \
  -Dvulkan-drivers=virtio \
  -Degl=disabled \
  -Dgbm=disabled \
  -Dglx=disabled \
  -Dopengl=false \
  -Dgles1=disabled \
  -Dgles2=disabled \
  -Dllvm=disabled \
  -Dxmlconfig=disabled \
  -Dvalgrind=disabled \
  -Dtests=false \
  -Dzstd=disabled \
  -Dvideo-codecs= \
  -Dshader-cache=disabled; then
  echo "MESA_SETUP_RETRY=simplified"
  rm -rf "$WORK/build"
  meson setup "$WORK/build" "$WORK/mesa" \
    --prefix="$WORK/prefix" \
    -Dbuildtype=release \
    -Dgallium-drivers= \
    -Dvulkan-drivers=virtio \
    -Dglx=disabled \
    -Dllvm=disabled \
    -Dtests=false
fi

ninja -C "$WORK/build" -j"$(nproc)"
ninja -C "$WORK/build" install

SO=$(find "$WORK/prefix" -name 'libvulkan_virtio.so*' -type f | head -1)
ICD=$(find "$WORK/prefix" -name '*virtio_icd*.json' -type f | head -1)
[ -n "$SO" ] || { echo "MISSING libvulkan_virtio.so"; find "$WORK/prefix" -type f | head -40; exit 1; }
cp "$SO" "$OUT/libvulkan_virtio.so"
if [ -n "$ICD" ]; then
  cp "$ICD" "$OUT/virtio_icd.aarch64.json"
else
  cat > "$OUT/virtio_icd.aarch64.json" <<JSON
{
  "file_format_version": "1.0.0",
  "ICD": {
    "library_path": "./libvulkan_virtio.so",
    "api_version": "1.3.0"
  }
}
JSON
fi
# Ensure ICD points to local staged name
OUT_DIR="$OUT" python3 - <<'PY'
import json, pathlib, os
p=pathlib.Path(os.environ['OUT_DIR'])/'virtio_icd.aarch64.json'
j=json.loads(p.read_text())
icd=j.get('ICD', j)
icd['library_path'] = './libvulkan_virtio.so'
p.write_text(json.dumps(j, indent=2)+"\n")
print('ICD_OK')
PY

cat > "$OUT/SOURCES.txt" <<EOF
mesa_repo=$MESA_REPO
mesa_commit=$MESA_COMMIT
mesa_version=mesa-25.3.6
license=MIT
patch=patches/venus/mesa-vtest-hostlink.patch
EOF
(cd "$OUT" && sha256sum libvulkan_virtio.so virtio_icd.aarch64.json SOURCES.txt > SHA256SUMS)
echo "MESA_VENUS_GUEST_BUILT=1"
ls -la "$OUT"
