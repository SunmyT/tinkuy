const { after, before, test } = require("node:test");
const { readFileSync } = require("node:fs");
const { assertFails, assertSucceeds, initializeTestEnvironment } = require("@firebase/rules-unit-testing");
const { doc, deleteDoc, getDoc, serverTimestamp, setDoc, updateDoc } = require("firebase/firestore");

let env;
const profile = {
    uid: "buyer-a",
    names: "Rosa",
    surnames: "Quispe",
    email: "buyer-a@example.test",
    phone: "123456789",
    photoPath: "https://res.cloudinary.com/demo/image/upload/profile.webp",
    updatedAt: 1800000000000,
};

// Prepara un entorno aislado con las reglas que se van a comprobar.
before(async () => {
    env = await initializeTestEnvironment({
        projectId: "demo-tinkuy-profile",
        firestore: { rules: readFileSync("firestore.team-proposal.rules", "utf8") },
    });
});

// Cierra el entorno de prueba y libera los recursos del emulador.
after(async () => { await env?.cleanup(); });

// Crea un contexto de Firestore que representa a la cuenta de prueba indicada.
function account(uid) {
    return env.authenticatedContext(uid, { email: `${uid}@example.test` }).firestore();
}

// Comprueba que los perfiles antiguos se puedan editar sin una fecha de creación.
test("legacy numeric profiles can be updated without a createdAt field", async () => {
    const owner = doc(account("buyer-a"), "users/buyer-a");
    const foreign = doc(account("buyer-b"), "users/buyer-a");
    await assertSucceeds(setDoc(owner, profile));
    await assertSucceeds(updateDoc(owner, { phone: "987654321", updatedAt: 1800000001000 }));
    await assertFails(updateDoc(owner, { password: "fixture", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(owner, { role: "admin", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(owner, { updatedAt: "1800000001000" }));
    await assertFails(updateDoc(owner, { photoPath: ["invalid"], updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(owner, { uid: "buyer-b", updatedAt: serverTimestamp() }));
    await assertFails(getDoc(foreign));
    await assertFails(deleteDoc(owner));
});

// Comprueba que los perfiles nuevos usen la fecha del servidor y conserven su fecha de creación.
test("new profiles accept server timestamps and keep createdAt immutable", async () => {
    const owner = doc(account("new-account"), "users/new-account");
    await assertSucceeds(setDoc(owner, {
        ...profile, uid: "new-account", email: "new-account@example.test",
        createdAt: serverTimestamp(), updatedAt: serverTimestamp(),
    }));
    await assertSucceeds(updateDoc(owner, { phone: "", updatedAt: serverTimestamp() }));
    await assertFails(updateDoc(owner, { createdAt: serverTimestamp(), updatedAt: serverTimestamp() }));
});

// Comprueba el acceso previsto y que no se puedan reasignar los identificadores protegidos.
test("existing collection access is preserved and authorization identifiers cannot be reassigned", async () => {
    const buyer = account("buyer-a");
    const producer = account("producer-a");
    const outsider = account("outsider");
    const item = "users/buyer-a/cartItems/item";
    await assertSucceeds(setDoc(doc(buyer, item), { userId: "buyer-a", productId: "product" }));
    await assertSucceeds(updateDoc(doc(buyer, item), { quantity: 2 }));
    await assertFails(getDoc(doc(outsider, item)));
    await assertFails(updateDoc(doc(buyer, item), { userId: "outsider" }));
    const product = doc(producer, "products/product");
    await assertSucceeds(setDoc(product, { ownerId: "producer-a", isActive: true }));
    await assertSucceeds(getDoc(doc(buyer, "products/product")));
    await assertFails(updateDoc(product, { ownerId: "outsider" }));

    for (const [path, author, relation] of [
        ["quoteRequests/request", buyer, { productId: "product" }],
        ["proposals/proposal", producer, { requestId: "request" }],
        ["orders/order", buyer, { sourceId: "proposal", sourceType: "PROPOSAL" }],
    ]) {
        await assertSucceeds(setDoc(doc(author, path), { buyerId: "buyer-a", producerId: "producer-a", ...relation }));
        await assertSucceeds(getDoc(doc(buyer, path)));
        await assertSucceeds(updateDoc(doc(producer, path), { updatedAt: 1800000001000 }));
        await assertFails(updateDoc(doc(producer, path), { buyerId: "outsider" }));
        await assertFails(updateDoc(doc(buyer, path), { producerId: "outsider" }));
        for (const key of Object.keys(relation)) {
            await assertFails(updateDoc(doc(buyer, path), { [key]: "other" }));
        }
        await assertFails(getDoc(doc(outsider, path)));
    }
});
