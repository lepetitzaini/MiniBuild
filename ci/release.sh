#!/usr/bin/env bash
set -euo pipefail

ref="$BUILD_SOURCEBRANCH"
if [[ "$BUILD_REASON" == PullRequest || "$ref" == refs/tags/latest ]]; then
    exit 0
fi
case "$ref" in
    refs/heads/main) tag=latest ;;
    refs/tags/*) tag="${ref#refs/tags/}" ;;
    *) exit 0 ;;
esac

: "${GH_TOKEN:?Set MINIBUILD_RELEASE_TOKEN in the protected variable group}"
: "${GH_REPO:?Expected a GitHub repository name}"
assets=(
    "$PIPELINE_WORKSPACE/release-linux/MiniBuild.deb"
    "$PIPELINE_WORKSPACE/release-windows/MiniBuild.msi"
    "$PIPELINE_WORKSPACE/release-linux/minibuild-cli.jar"
)
for asset in "${assets[@]}"; do
    if [[ ! -s "$asset" ]]; then
        echo "Missing release asset $asset" >&2
        exit 1
    fi
done

if [[ "$tag" == latest ]]; then
    head=$(gh api "repos/$GH_REPO/commits/main" --jq .sha)
    if [[ "$head" != "$BUILD_SOURCEVERSION" ]]; then
        echo "A newer main commit superseded this build."
        exit 0
    fi
    notes="Automated build of main at $BUILD_SOURCEVERSION."
    if prerelease=$(gh release view latest --json isPrerelease --jq .isPrerelease 2>/dev/null); then
        if [[ "$prerelease" != true ]]; then
            echo "The reserved latest release must be a prerelease." >&2
            exit 1
        fi
        gh release upload latest "${assets[@]}" --clobber
        gh api --method PATCH "repos/$GH_REPO/git/refs/tags/latest" \
            -f sha="$BUILD_SOURCEVERSION" -F force=true --silent
        gh release edit latest --prerelease --notes "$notes"
    else
        gh release create latest "${assets[@]}" --target "$BUILD_SOURCEVERSION" \
            --prerelease --latest=false --title "MiniBuild latest" --notes "$notes"
    fi
elif gh release view "$tag" > /dev/null 2>&1; then
    # Preserve release notes, title and any unrelated assets on reruns.
    gh release upload "$tag" "${assets[@]}" --clobber
else
    gh release create "$tag" "${assets[@]}" --verify-tag \
        --title "MiniBuild $tag" --notes "Built from $BUILD_SOURCEVERSION."
fi
