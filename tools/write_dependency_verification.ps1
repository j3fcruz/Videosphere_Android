# Generates gradle/verification-metadata.xml (SHA-256 of every resolved artifact). Trust-on-first-use: the hashes only
# prove the artifacts did not change AFTER this run. Review the file, commit it, then use `gradlew --dependency-verification strict`.
.\gradlew.bat --write-verification-metadata sha256 :app:assembleDebug :app:assembleRelease :app:lintDebug :core:test :data:testDebugUnitTest --console=plain
