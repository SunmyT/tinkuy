const { after, before, test } = require("node:test");
const { readFileSync } = require("node:fs");
const { assertFails, assertSucceeds, initializeTestEnvironment } = require("@firebase/rules-unit-testing");
const { collection, deleteDoc, doc, getDoc, getDocs, serverTimestamp, setDoc, updateDoc } = require("firebase/firestore");

let env;
const projectId = "demo-tinkuy-profile";

// Prepara un entorno aislado con las reglas que se van a comprobar.
before(async () => {
    env = await initializeTestEnvironment({
        projectId,
        firestore: { rules: readFileSync("firestore.rules", "utf8") },
    });
});

// Cierra el entorno de prueba y libera los recursos del emulador.
after(async () => {
    await env?.cleanup();
});

// Comprueba que los campos de un perfil solo se puedan gestionar desde su propia cuenta.
test("only the owner can manage the allowed profile fields", async () => {
    const alice = env.authenticatedContext("alice", { email: "alice@example.test" }).firestore();
    const bob = env.authenticatedContext("bob", { email: "bob@example.test" }).firestore();
    const guest = env.unauthenticatedContext().firestore();
    const own = doc(alice, "users/alice");
    const fromBob = doc(bob, "users/alice");

    await assertSucceeds(setDoc(own, {
        uid: "alice",
        names: "Rosa",
        surnames: "Quispe",
        email: "alice@example.test",
        phone: "987654321",
        createdAt: serverTimestamp(),
        updatedAt: serverTimestamp(),
    }));
    await assertSucceeds(getDoc(own));
    await assertSucceeds(updateDoc(own, { phone: "123456789", updatedAt: serverTimestamp() }));
    await assertFails(getDoc(fromBob));
    await assertFails(getDoc(doc(guest, "users/alice")));
    await assertFails(getDocs(collection(alice, "users")));
    await assertFails(updateDoc(fromBob, { phone: "123456789", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(own, { uid: "bob", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(own, { email: "bob@example.test", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(own, { role: "admin", updatedAt: serverTimestamp() }));
    await assertFails(deleteDoc(own));
});

// Comprueba que las reglas iniciales mantengan cerradas las rutas comerciales.
test("commercial paths stay closed pending the team contract", async () => {
    const alice = env.authenticatedContext("alice", { email: "alice@example.test" }).firestore();
    const bob = env.authenticatedContext("bob", { email: "bob@example.test" }).firestore();

    await assertFails(getDoc(doc(bob, "users/alice/cartItems/item")));
    for (const path of ["users/alice/cartItems/item", "categories/id", "products/id",
        "quoteRequests/id", "proposals/id", "orders/id"]) {
        await assertFails(getDoc(doc(alice, path)));
        await assertFails(setDoc(doc(alice, path), { ownerId: "alice" }));
    }
});
