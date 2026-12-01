# Optional private native upgrades

A private bundle may supply `private-config/native-upgrades.txt` with one line per known old library in
the form `filename.dll OLD_SHA256 NEW_SHA256`. Before replacement, the installed DLL and the payload
must match the manifest hashes. A missing or incomplete backup is written through a temporary file
and verified against the old hash. Repeated startup skips a DLL whose hash already matches the upgrade.

No upgrade manifest, library, hashes of private data, or game exports are included by this change. Keep backups out of published bundles.
