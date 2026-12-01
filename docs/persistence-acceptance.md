# Corpse persistence acceptance

The opt-in fixture uses an isolated world and is excluded from release jars. In the repository root,
prepare `forge/build/persistence-acceptance/eula.txt` and `server.properties` (bind to `127.0.0.1`).
Copy your existing private `config/activeragdoll` into that directory.

Run `./gradlew -p forge -PpersistenceAcceptance=write runServer`, followed by
`./gradlew -p forge -PpersistenceAcceptance=read runServer`. Expect
`acceptance-write.passed` and `acceptance-restart-and-chunk-reload.passed`.
The fixture checks intact and severed corpses at both sizes, including equipment, appearance and lifetime.

For the missing-runtime case, move the library out of the fixture config and run the same command
with `-PpersistenceAcceptance=missing-dll`. Expect `acceptance-missing-dll.passed`.
Put the library back and run the read stage to confirm the corpses still restore. The fixture saves and
shuts down after each stage. Clear markers from earlier runs before repeating.
