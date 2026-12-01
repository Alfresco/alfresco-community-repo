#!/usr/bin/env bash

set +x

# Only the changed files are formatted: this branch's code was never reformatted as a whole, so its pom defaults
# spotless-include-list to NO_AUTOMATED_FORMATTING.
if [[ -n ${GITHUB_MODIFIED_FILES} ]]
then
  modified_files=${GITHUB_MODIFIED_FILES}
elif [[ -n ${GITHUB_ACTIONS} ]]
then
  # Nothing is staged in CI: on a PR, use the files it changes against its base branch; on a push, the pushed commit's
  # files. CI checks out the full history (fetch-depth: 0), so both refs are available.
  if [[ -n ${GITHUB_BASE_REF} ]]
  then
    modified_files=$(git diff --name-only --diff-filter=ACMR "origin/${GITHUB_BASE_REF}...HEAD")
  else
    modified_files=$(git diff --name-only --diff-filter=ACMR HEAD~1 HEAD)
  fi
else
  modified_files=$(git diff --cached --name-only --diff-filter=ACMR)
fi

echo "Checking format and headers of:" ${modified_files:-"(no changed files)"}
# pre-commit only shows a hook's output when it fails, so in CI also list the files in the job summary
if [[ -n ${GITHUB_STEP_SUMMARY} ]]
then
  {
    echo "### Format and header check (scripts/hooks/check-format-and-headers.sh)"
    echo "Files checked:"
    for file in ${modified_files:-"(no changed files)"}
    do
      echo "- \`${file}\`"
    done
  } >> "${GITHUB_STEP_SUMMARY}"
fi

include_list=""
for file in ${modified_files}
do
  include_list="${include_list},${file}"
done
include_list=${include_list:1}

mvn spotless:apply validate -DlicenseUpdateHeaders=true -Pags,all-tas-tests -Dspotless-include-list="${include_list}" > /dev/null || true

all_nonconformant_files=$(git diff --name-only --diff-filter=ACMR)

for file in ${all_nonconformant_files}
do
  revert=1
  for modified_file in ${modified_files}
  do
    if [[ "${modified_file}" == "${file}" ]]
    then
      revert=0
      break
    fi
  done
  if [[ ${revert} == 1 ]]
  then
    git checkout -- "${file}"
  fi
done

set -x
