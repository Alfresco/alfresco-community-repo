#!/usr/bin/env bash

set +x

# Only the changed Java files are formatted: this branch's code was never reformatted as a whole, so its pom defaults
# spotless-include-list to NO_AUTOMATED_FORMATTING.
compared=()
if [[ -n ${GITHUB_MODIFIED_FILES} ]]
then
  changed_files=${GITHUB_MODIFIED_FILES}
elif [[ -n ${GITHUB_ACTIONS} ]]
then
  # Nothing is staged in CI, so compare HEAD with a base commit:
  # - on a PR, HEAD is GitHub's merge commit; its first parent is the base branch commit it was merged onto, so the
  #   comparison covers every commit in the PR;
  # - on a push, the branch tip before the push (the event's "before"), so every pushed commit is checked. For a new
  #   branch ("before" is all zeros), or when that commit is gone (after a force-push), use HEAD's first parent.
  # The pre-commit action checks the repository out again with fetch-depth: 1, which leaves no history (no HEAD~1, no
  # merge base). Comparing two commits needs none, and the commits named here remain from the job's earlier full
  # checkout.
  base=""
  if [[ ${GITHUB_EVENT_NAME} == "push" && -f ${GITHUB_EVENT_PATH} ]]
  then
    before=$(jq -r '.before // empty' "${GITHUB_EVENT_PATH}" 2>/dev/null)
    if [[ -n ${before} && ! ${before} =~ ^0+$ ]] && git cat-file -e "${before}^{commit}" 2>/dev/null
    then
      base=${before}
    fi
  fi
  if [[ -z ${base} ]]
  then
    base=$(git cat-file -p HEAD | sed -n 's/^parent //p' | head -n 1)
  fi
  compared=("${base:-(HEAD has no parent)}" "HEAD")
  # If the changed files cannot be listed, fail instead of checking nothing
  if ! changed_files=$(git diff --name-only --diff-filter=ACMR "${compared[@]}" 2>&1)
  then
    echo "The format and header check could not list the changed files (git diff ${compared[*]}): ${changed_files}"
    if [[ -n ${GITHUB_STEP_SUMMARY} ]]
    then
      printf '### Format and header check\nCould not list the changed files with `git diff %s`:\n```\n%s\n```\n' \
        "${compared[*]}" "${changed_files}" >> "${GITHUB_STEP_SUMMARY}"
    fi
    exit 1
  fi
  echo "Changed files from: git diff ${compared[*]}"
else
  changed_files=$(git diff --cached --name-only --diff-filter=ACMR)
fi

# spotless is configured as a Java formatter: any other file in its include list (a YAML or shell file, say) makes it
# fail before it formats anything, so only Java files are passed to it
modified_files=""
for file in ${changed_files}
do
  if [[ "${file}" == *.java ]]
  then
    modified_files="${modified_files} ${file}"
  fi
done

echo "Checking format and headers of:" ${modified_files:-"(no changed Java files)"}
# pre-commit only shows a hook's output when it fails, so in CI also list the files in the job summary
if [[ -n ${GITHUB_STEP_SUMMARY} ]]
then
  {
    echo "### Format and header check (scripts/hooks/check-format-and-headers.sh)"
    if [[ ${#compared[@]} -gt 0 ]]
    then
      echo "Changed files from \`git diff ${compared[*]}\`. Java files checked:"
    else
      echo "Java files checked:"
    fi
    for file in ${modified_files:-"(no changed Java files)"}
    do
      echo "- \`${file}\`"
    done
  } >> "${GITHUB_STEP_SUMMARY}"
fi

if [[ -z ${modified_files} ]]
then
  exit 0
fi

include_list=""
for file in ${modified_files}
do
  include_list="${include_list},${file}"
done
include_list=${include_list:1}

mvn_log=$(mktemp)
if ! mvn spotless:apply validate -DlicenseUpdateHeaders=true -Pags,all-tas-tests -Dspotless-include-list="${include_list}" > "${mvn_log}" 2>&1
then
  # In CI a Maven failure must not look like a passing check.
  if [[ -n ${GITHUB_ACTIONS} ]]
  then
    echo "The format and header check could not run because Maven failed. Last lines of its output:"
    tail -n 30 "${mvn_log}"
    rm -f "${mvn_log}"
    exit 1
  fi
fi
rm -f "${mvn_log}"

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
