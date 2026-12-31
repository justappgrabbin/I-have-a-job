const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_automind";
const BOB_UID = "bob_automind";

const [emulatorHost, emulatorPortStr] = (
  process.env.FIRESTORE_EMULATOR_HOST || "127.0.0.1:8085"
).split(":");
const emulatorPort = parseInt(emulatorPortStr, 10);

before(async () => {
  const rules = fs.readFileSync("./firestore.rules", "utf8");
  testEnv = await initializeTestEnvironment({
    projectId: PROJECT_ID,
    firestore: {
      rules,
      host: emulatorHost,
      port: emulatorPort,
    },
  });
});

after(async () => {
  if (testEnv) {
    await testEnv.cleanup();
  }
});

beforeEach(async () => {
  if (testEnv) {
    await testEnv.clearFirestore();
  }
});

test("Unauthenticated users cannot read or write any AutoMind collection", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  const past = new Date(Date.now() - 1000);
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/messages`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/treeNodes`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/knowledgeItems`).get());
  await assertFails(unauthDb.collection(`users/${ALICE_UID}/modules`).get());
  await assertFails(
    unauthDb.doc(`users/${ALICE_UID}/messages/msg_1`).set({
      role: "user",
      text: "Hello",
      createdAt: past,
      updatedAt: past,
    })
  );
});

test("Owner can CRUD chat messages; ghost fields and future timestamps fail", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);
  const future = new Date(Date.now() + 60000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/messages/msg_1`).set({
      role: "user",
      text: "Build my adaptive link hub",
      strategyTag: "PLAN",
      modelName: "gemini-4-hydrogen",
      linkedIds: ["src_1"],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/messages`).get());
  await assertFails(bobDb.collection(`users/${ALICE_UID}/messages`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/messages/msg_1`).get());

  // Ghost field / @DocumentId id injection rejected
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/messages/msg_2`).set({
      id: "msg_2",
      role: "user",
      text: "Bad payload",
      createdAt: past,
      updatedAt: past,
    })
  );

  // Future timestamp rejected
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/messages/msg_3`).set({
      role: "user",
      text: "Time travel",
      createdAt: future,
      updatedAt: future,
    })
  );

  // Immutable role/createdAt update rejected
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/messages/msg_1`).update({
      role: "assistant",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertSucceeds(aliceDb.doc(`users/${ALICE_UID}/messages/msg_1`).delete());
});

test("Owner can manage treeNodes, knowledgeItems, and modules with strict partial updates", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const past = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/treeNodes/node_root`).set({
      parentId: "",
      title: "Root Objective",
      approach: "Consolidate links into one synthesis pipeline",
      codeSnippet: "fun synthesize(links: List<String>) = ...",
      status: "PROMISING",
      score: 82,
      depth: 0,
      tags: ["root", "automind"],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/treeNodes/node_root`).update({
      status: "VALIDATED",
      score: 94,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Score out of bounds fails
  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/treeNodes/node_root`).update({
      score: 120,
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Knowledge item CRUD
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/knowledgeItems/item_1`).set({
      title: "AutoMind Paper",
      url: "https://arxiv.org/html/2506.10974v4",
      category: "LINK",
      notes: "Curated knowledge base + tree search + self-adaptive coding",
      summary: "Adaptive agent architecture for multi-step plans.",
      tags: ["paper", "agent"],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(aliceDb.collection(`users/${ALICE_UID}/knowledgeItems`).get());
  await assertFails(bobDb.doc(`users/${ALICE_UID}/knowledgeItems/item_1`).delete());

  // Adaptive module CRUD
  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/modules/mod_1`).set({
      name: "Link Intake Pipeline",
      purpose: "Capture and classify multiple research links",
      moduleType: "CHECKLIST",
      version: 1,
      sourceLanguage: "KOTLIN",
      sourceDraft: "data class SourceItem(val title: String, val url: String)",
      fieldLabels: ["Capture URL", "Tag Domain", "Run Synthesis"],
      completedFields: [],
      fieldEntries: [],
      evolutionLog: ["v1: Initial declarative blueprint"],
      createdAt: past,
      updatedAt: past,
    })
  );

  await assertSucceeds(
    aliceDb.doc(`users/${ALICE_UID}/modules/mod_1`).update({
      version: 2,
      completedFields: ["Capture URL"],
      evolutionLog: [
        "v1: Initial declarative blueprint",
        "v2: Added synthesis checkpoint",
      ],
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  await assertFails(
    aliceDb.doc(`users/${ALICE_UID}/modules/mod_1`).update({
      createdAt: new Date(Date.now() - 200),
      updatedAt: new Date(Date.now() - 100),
    })
  );
});
