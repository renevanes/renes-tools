Fictieve testkluizen. Geen gebruikersgegevens.

- `groups_and_entries`, `ver4_argon2`, `ver3_aes`: uit de [Kotpass-testset v0.13.0](https://github.com/keemobile/kotpass/tree/4e0bd6b/kotpass/src/test/resources) (MIT, zie app/keepass/kotpass.txt). Wachtwoordzin `1`.
- `v3_wachtwoord`, `v3_sleutelbestand`, `v3_alleen_sleutel`: KDBX 3.1, gemaakt met pykeepass uit `ver3_aes`, met één verzonnen item. Wachtwoordzin `1`; sleutelbestand `sleutelbestand.key` (willekeurige bytes).
- `v4_sleutel`: KDBX 4 met de standaard van pykeepass/KeePassXC (Argon2d, 64 MiB, 14 rondes), wachtwoordzin `1` en het XML-sleutelbestand (versie 2.0) `sleutelbestand2.keyx`.
