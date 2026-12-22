#!/usr/bin/env bash
# Run in a clean checkout. Only the two reviewed profile paths belong in the patch.
set -euo pipefail
[[ "$PROFILE" =~ ^([a-zA-Z0-9_-]+/)+profile\.yaml$ && -f "$PROFILE" && ! -L "$PROFILE" ]] || {
  echo "::error::PROOFSTACK_PROFILE debe apuntar a un profile.yaml versionado"; exit 1;
}
dir=$(dirname "$PROFILE")
base="$dir/github-baseline.tsv"
git ls-files --error-unmatch -- "$PROFILE" >/dev/null
[[ ! -L "$base" && -z "$(git status --porcelain -- "$dir")" ]] || {
  echo "::error::El directorio del perfil no está limpio"; exit 1;
}
jar=proofstack-cli/target/proofstack.jar
work=$(mktemp -d)
if [[ "${REVIEW:-}" == true ]]; then
  java -jar "$jar" review-github "$PROFILE" --account "$OWNER" --out "$work/review" | tee "$work/review.log"
  if [[ -f "$work/review/profile.yaml" ]]; then cp "$work/review/profile.yaml" "$PROFILE"; fi
  if [[ -f "$work/review/github-baseline.tsv" ]]; then cp "$work/review/github-baseline.tsv" "$base"; fi
fi
args=(setup "$dir" --skip-linkedin --no-studio --yes)
if ! grep -qE 'url: "?https://github\.com/[A-Za-z0-9-]+/?"? *\}? *$' "$PROFILE"; then args+=(--github "$OWNER"); fi
java -jar "$jar" "${args[@]}" | tee "$work/setup.log"
java -jar "$jar" validate "$PROFILE"
# Record new associations now, so accepting this draft doesn't cause a baseline-only PR next week.
if [[ "${REVIEW:-}" == true ]] && grep -qE '^[[:space:]]+\+ ' "$work/setup.log"; then
  java -jar "$jar" review-github "$PROFILE" --account "$OWNER" --out "$work/after"
  if [[ -f "$work/after/profile.yaml" ]]; then
    echo "::error::Los metadatos cambiaron durante la importación. Vuelve a ejecutar el flujo."
    exit 1
  fi
  if [[ -f "$work/after/github-baseline.tsv" ]]; then cp "$work/after/github-baseline.tsv" "$base"; fi
fi
git add -- "$PROFILE"
if [[ "${REVIEW:-}" == true && -f "$base" ]]; then git add -- "$base"; fi
if git diff --cached --quiet -- "$PROFILE" "$base"; then
  echo "changed=false" >> "$GITHUB_OUTPUT"
  echo "Sin cambios en el perfil ni en las referencias de GitHub." >> "$GITHUB_STEP_SUMMARY"
  exit 0
fi
out=target/profile-review
mkdir -p target
mkdir "$out"
git diff --cached --binary -- "$PROFILE" "$base" > "$out/changes.patch"
git apply --reverse --check "$out/changes.patch"
cp "$PROFILE" "$out/profile.yaml"
if [[ "${REVIEW:-}" == true && -f "$base" ]]; then cp "$base" "$out/github-baseline.tsv"; fi
{
  echo "### Revisión semanal de GitHub"
  echo
  echo "Perfil de origen en la revisión $GITHUB_SHA."
  echo
  echo "Proyectos nuevos y cambios de metadatos propuestos"
  echo
  sed -nE 's/^[[:space:]]+\+ /- /p' "$work/setup.log"
  if [[ -f "$work/review.log" ]]; then
    cat "$work/review.log"
    echo
    echo "Comprueba también github-baseline.tsv. Los conflictos conservan tu texto local."
  fi
  echo
  echo "Revisa las diferencias, completa los campos TODO y comprueba el perfil con doctor antes de publicar. No se modifica la rama principal."
} > "$out/review.md"
cat "$out/review.md" >> "$GITHUB_STEP_SUMMARY"
echo "changed=true" >> "$GITHUB_OUTPUT"
