#!/bin/bash
# Control: v7 timestamps shifted above all fixed bootstrap keys. One run each for varchar (A) and native uuid (B).
set -e
cd ~/repositories/alfresco-community-repo
OFF=$(cat /tmp/v7offset.txt)
EXTRA_MVN_ARGS="-Dalf.uuid.v7.offset.ms=$OFF" PRODENG-380/acs-ladder/run-step.sh controlA-v7-varchar-shifted 200000 1
git apply --include='*dbscripts*' PRODENG-380/acs-ladder/patches/step1-native-uuid.patch
EXTRA_MVN_ARGS="-Dalf.uuid.v7.offset.ms=$OFF" DB_URL_SUFFIX='?stringtype=unspecified' PRODENG-380/acs-ladder/run-step.sh controlB-v7-uuid-shifted 200000 1
patch -R core/src/main/java/org/alfresco/util/GUID.java < PRODENG-380/acs-ladder/patches/control-v7-time-offset.diff
