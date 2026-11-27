#!/usr/bin/env bash
# Development helper only. DO NOT run on a release checkout:
# patches/0004-only-bluetooth-touchpad.patch is generated from the release
# working tree and is NOT reproducible from submodule commit history.
set -euo pipefail
base=$(git -C src merge-base origin/main HEAD)
git -C src format-patch "$base"..HEAD -o ../patches --no-signature --no-stat --zero-commit -N
# git fetch origin && git rebase origin/main
