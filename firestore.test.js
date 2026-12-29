const {
  initializeTestEnvironment,
  assertFails,
  assertSucceeds,
} = require("@firebase/rules-unit-testing");
const { test, before, after, beforeEach } = require("node:test");
const fs = require("node:fs");

let testEnv;
const PROJECT_ID = process.env.GCP_PROJECT || "demo-no-project";
const ALICE_UID = "alice_123";
const BOB_UID = "bob_456";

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

test("Unauthenticated user cannot read or write user profile, phrases, or chat turns", async () => {
  const unauthDb = testEnv.unauthenticatedContext().firestore();
  await assertFails(unauthDb.collection("users").doc(ALICE_UID).get());
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_phrases")
      .get()
  );
  await assertFails(
    unauthDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_phrases")
      .doc("phrase_1")
      .set({
        userId: ALICE_UID,
        wordOrPhrase: "Eloquent",
        meaningAndExample: "Fluent and persuasive",
        grammarTip: "",
        scenarioTitle: "Daily Free Talk",
        createdAt: new Date(Date.now() - 1000),
      })
  );
});

test("Owner can create and partially update UserProfile with valid schema", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const created = new Date(Date.now() - 5000);

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).set({
      userId: ALICE_UID,
      displayName: "Prince",
      tutorLevel: "BEGINNER",
      explainInHinglish: true,
      liveCallAutoListen: true,
      speechSpeed: "NATURAL",
      voiceAccent: "INDIA",
      voicePersona: "Zephyr",
      selectedScenarioId: "free_talk",
      createdAt: created,
      updatedAt: created,
    })
  );

  await assertSucceeds(
    aliceDb.collection("users").doc(ALICE_UID).update({
      tutorLevel: "INTERMEDIATE",
      voicePersona: "Kore",
      updatedAt: new Date(Date.now() - 1000),
    })
  );

  // Reject immutable createdAt mutation
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      createdAt: new Date(Date.now() - 500),
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject ghost field
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      isAdmin: true,
      updatedAt: new Date(Date.now() - 500),
    })
  );

  // Reject invalid enum
  await assertFails(
    aliceDb.collection("users").doc(ALICE_UID).update({
      voicePersona: "UnknownVoice",
      updatedAt: new Date(Date.now() - 500),
    })
  );
});

test("Owner can create, list, and delete SavedPhrase and ChatTurn, while cross-user access fails", async () => {
  const aliceDb = testEnv.authenticatedContext(ALICE_UID).firestore();
  const bobDb = testEnv.authenticatedContext(BOB_UID).firestore();
  const created = new Date(Date.now() - 3000);

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_phrases")
      .doc("phrase_1")
      .set({
        userId: ALICE_UID,
        wordOrPhrase: "By the way",
        meaningAndExample: "Used to introduce a related topic.",
        grammarTip: "",
        scenarioTitle: "Daily Free Talk",
        createdAt: created,
      })
  );

  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chat_turns")
      .doc("turn_1")
      .set({
        userId: ALICE_UID,
        sessionId: "sess_1",
        scenarioId: "free_talk",
        senderRole: "tutor",
        spokenText: "How was your day?",
        hinglishExplanation: "Aapka din kaisa raha?",
        grammarTip: "",
        vocabWord: "Productivity",
        vocabMeaning: "Getting meaningful work done",
        createdAt: created,
      })
  );

  // Owner queries succeed (including empty/ordered queries)
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_phrases")
      .orderBy("createdAt", "desc")
      .get()
  );
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chat_turns")
      .orderBy("createdAt", "desc")
      .limit(100)
      .get()
  );

  // Cross-user read/write/delete denied
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_phrases")
      .get()
  );
  await assertFails(
    bobDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_phrases")
      .doc("phrase_1")
      .delete()
  );

  // Reject @DocumentId 'id' leakage or future timestamp
  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_phrases")
      .doc("phrase_bad")
      .set({
        id: "phrase_bad",
        userId: ALICE_UID,
        wordOrPhrase: "Test",
        meaningAndExample: "Test",
        grammarTip: "",
        scenarioTitle: "Daily Free Talk",
        createdAt: created,
      })
  );

  await assertFails(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("chat_turns")
      .doc("turn_future")
      .set({
        userId: ALICE_UID,
        sessionId: "sess_1",
        scenarioId: "free_talk",
        senderRole: "user",
        spokenText: "Hello",
        hinglishExplanation: "",
        grammarTip: "",
        vocabWord: "",
        vocabMeaning: "",
        createdAt: new Date(Date.now() + 60000),
      })
  );

  // Owner delete succeeds
  await assertSucceeds(
    aliceDb
      .collection("users")
      .doc(ALICE_UID)
      .collection("saved_phrases")
      .doc("phrase_1")
      .delete()
  );
});
