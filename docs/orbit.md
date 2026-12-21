# Orbit «المدار»

Orbit links the devices a person signs in to with the same Mawja account, so they can hand off what
plays («كمّل هنا» / Continue here), pass a copied video link, use one device as a remote for another
and ask another device to download a video. There is no LAN channel: everything goes through the
account's own Firestore documents, and the server stores only ciphertext.

## Pairing (once per pair of devices)

1. Device A creates `users/{uid}/orbitPair/{offerId}` with `state: open`, its device id and name and
   an ECDH P-256 public key, and shows a QR code `MAWJA-ORBIT/1;o=<offerId>;c=<code>` plus the
   6-digit code. The code is never written to the server.
2. Device B scans the QR code (or types the code, which answers the newest open offer), derives the
   keys (HKDF over the ECDH secret, salted with the offer id and code, bound to both public keys) and
   writes `state: answered` with its own key and an HMAC tag proving it knows the code.
3. A checks the tag and writes `state: done` with its own tag; B checks it, both store the pair key
   sealed by the Android Keystore, and B deletes the document. Offers expire after 5 minutes (rules:
   10 minutes).

Free links two devices (this one and one more); paid tiers have no limit. After a downgrade the
oldest pairing keeps working and the rest pause without being deleted.

## Messages

`users/{uid}/orbit/{to}_{slot}` with `from`, `to`, `slot`, `seq`, `n` (nonce), `c` (AES-256-GCM
ciphertext, header as associated data), `m` (HMAC-SHA256 over header, nonce and ciphertext) and the
server write time `at`. Slots: `handoff` (10 min), `clip` (2 min), `remote` (60 s, the sender's
last 12 commands, each run once), `dl` (24 h; queued only when "Allow downloads from my devices" is
on, otherwise a card asks), `bye` (unpair). Freshness compares `at` with the server read time, never
the phone clock; a per-sender, per-slot sequence guard drops replays.

Polling runs only while the app is in front and a device is paired: every 3 s during remote control,
15 s while in use, 45 s when idle. Handoff is skipped while watch history saving is paused.
