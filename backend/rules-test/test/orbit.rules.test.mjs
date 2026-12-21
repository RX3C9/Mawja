// SPDX-License-Identifier: GPL-3.0-or-later
// Firestore rules for Orbit (docs/orbit.md): users/{uid}/orbit/{to}_{slot} sealed messages and
// users/{uid}/orbitPair/{offerId} pairing handshakes, owner-only and shape-checked.
// Run: npm test (starts the emulator; needs Java 21).
import { after, before, beforeEach, test } from "node:test";
import { readFileSync } from "node:fs";
import { assertFails, assertSucceeds, initializeTestEnvironment } from "@firebase/rules-unit-testing";
import {
  Timestamp, collection, deleteDoc, doc, getDoc, getDocs, query, serverTimestamp, setDoc, updateDoc, where,
} from "firebase/firestore";

let env;

before(async () => {
  env = await initializeTestEnvironment({
    projectId: "demo-mawja-orbit",
    firestore: { rules: readFileSync(new URL("../../firestore.rules", import.meta.url), "utf8") },
  });
});
after(async () => env?.cleanup());
beforeEach(async () => env.clearFirestore());

const user = (uid, claims) => env.authenticatedContext(uid, claims).firestore();
async function seed(path, data) {
  await env.withSecurityRulesDisabled(async (ctx) => setDoc(doc(ctx.firestore(), path), data));
}

const A = "0f8e7d6c-1111-4222-8333-944445555666";
const B = "1a2b3c4d-aaaa-4bbb-8ccc-9dddeeeeffff";
const msg = (over = {}) => ({
  from: A, to: B, slot: "handoff", seq: Date.now(),
  n: "AAAAAAAAAAAAAAAA", c: "Q2lwaGVydGV4dC1oZXJl", m: "a".repeat(43), at: serverTimestamp(), ...over,
});
const msgPath = (uid = "alice", to = B, slot = "handoff") => `users/${uid}/orbit/${to}_${slot}`;
const OFFER = "AbCdEfGhIjKlMnOp";
const pairPath = (uid = "alice", id = OFFER) => `users/${uid}/orbitPair/${id}`;
const offer = (over = {}) => ({ state: "open", fromId: A, fromName: "Mawja (Pixel 8)", pubA: "M".repeat(122), createdAt: serverTimestamp(), ...over });

test("orbit: the owner writes, reads, queries and deletes their messages (Free too)", async () => {
  await seed("users/alice", { tier: "free", status: "active" });
  const db = user("alice");
  for (const slot of ["handoff", "clip", "remote", "dl", "bye"]) {
    await assertSucceeds(setDoc(doc(db, msgPath("alice", B, slot)), msg({ slot })));
  }
  await assertSucceeds(setDoc(doc(db, msgPath()), msg({ seq: Date.now() + 5 })));
  await assertSucceeds(getDoc(doc(db, msgPath())));
  await assertSucceeds(getDocs(query(collection(db, "users/alice/orbit"), where("to", "==", B))));
  await assertSucceeds(deleteDoc(doc(db, msgPath())));
});

test("orbit: others cannot read or write someone's messages", async () => {
  await seed(msgPath(), { ...msg(), at: Timestamp.now() });
  await assertFails(getDoc(doc(user("bob"), msgPath())));
  await assertFails(setDoc(doc(user("bob"), msgPath()), msg()));
  await assertFails(deleteDoc(doc(user("bob"), msgPath())));
  await assertFails(getDoc(doc(env.unauthenticatedContext().firestore(), msgPath())));
});

test("orbit: message shape is enforced", async () => {
  const db = user("alice");
  await assertFails(setDoc(doc(db, msgPath()), msg({ slot: "clip" })), "doc id must be {to}_{slot}");
  await assertFails(setDoc(doc(db, msgPath("alice", B, "other")), msg({ slot: "other" })));
  await assertFails(setDoc(doc(db, msgPath()), msg({ at: Timestamp.fromMillis(0) })), "at must be the server time");
  await assertFails(setDoc(doc(db, msgPath()), msg({ seq: 0 })));
  await assertFails(setDoc(doc(db, msgPath()), msg({ seq: "1" })));
  await assertFails(setDoc(doc(db, msgPath()), msg({ c: "x".repeat(12001) })));
  await assertFails(setDoc(doc(db, msgPath()), msg({ c: "has spaces" })));
  await assertFails(setDoc(doc(db, msgPath()), msg({ plain: "hello" })), "no clear-text extras");
  await assertFails(setDoc(doc(db, msgPath("alice", A)), msg({ to: A })), "not to itself");
  const { m, ...noMac } = msg();
  await assertFails(setDoc(doc(db, msgPath()), noMac));
});

test("orbit: a banned owner cannot send", async () => {
  await assertFails(setDoc(doc(user("alice", { status: "banned" }), msgPath()), msg()));
});

test("orbit pairing: offer, answer, confirm, delete", async () => {
  const db = user("alice");
  await assertSucceeds(setDoc(doc(db, pairPath()), offer()));
  await assertSucceeds(getDocs(query(collection(db, "users/alice/orbitPair"), where("state", "==", "open"))));
  await assertSucceeds(updateDoc(doc(db, pairPath()), {
    state: "answered", toId: B, toName: "Mawja (Tab)", pubB: "N".repeat(122), macB: "b".repeat(43), answeredAt: serverTimestamp(),
  }));
  await assertSucceeds(updateDoc(doc(db, pairPath()), { state: "done", macA: "c".repeat(43) }));
  await assertSucceeds(deleteDoc(doc(db, pairPath())));
});

test("orbit pairing: bad offers and out-of-order steps are refused", async () => {
  const db = user("alice");
  await assertFails(setDoc(doc(db, pairPath("alice", "short")), offer()));
  await assertFails(setDoc(doc(db, pairPath()), offer({ state: "done" })));
  await assertFails(setDoc(doc(db, pairPath()), offer({ createdAt: Timestamp.fromMillis(0) })));
  await assertFails(setDoc(doc(db, pairPath()), offer({ code: "123456" })), "the code never goes to the server");
  await assertFails(setDoc(doc(user("bob"), pairPath()), offer()));

  await assertSucceeds(setDoc(doc(db, pairPath()), offer()));
  // Straight to done, swapping the offer's key, or answering as the offering device.
  await assertFails(updateDoc(doc(db, pairPath()), { state: "done", macA: "c".repeat(43) }));
  await assertFails(updateDoc(doc(db, pairPath()), { pubA: "X".repeat(122) }));
  await assertFails(updateDoc(doc(db, pairPath()), {
    state: "answered", toId: A, toName: "x", pubB: "N".repeat(122), macB: "b".repeat(43), answeredAt: serverTimestamp(),
  }));
  await assertFails(updateDoc(doc(user("bob"), pairPath()), { state: "answered" }));
});

test("orbit pairing: an offer older than ten minutes cannot be answered", async () => {
  await seed(pairPath(), { ...offer(), createdAt: Timestamp.fromMillis(Date.now() - 11 * 60_000) });
  await assertFails(updateDoc(doc(user("alice"), pairPath()), {
    state: "answered", toId: B, toName: "Mawja (Tab)", pubB: "N".repeat(122), macB: "b".repeat(43), answeredAt: serverTimestamp(),
  }));
  // The owner can still clean it up.
  await assertSucceeds(deleteDoc(doc(user("alice"), pairPath())));
});
