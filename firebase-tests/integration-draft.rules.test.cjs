const { after, before, test } = require("node:test");
const { readFileSync } = require("node:fs");
const { assertFails, assertSucceeds, initializeTestEnvironment } = require("@firebase/rules-unit-testing");
const { doc, getDoc, serverTimestamp, setDoc, updateDoc, writeBatch, Timestamp } = require("firebase/firestore");

const productId = "10000000-0000-4000-8000-000000000001";
const requestId = "10000000-0000-4000-8000-000000000002";
const proposalId = "10000000-0000-4000-8000-000000000003";
const timestamp = 1800000000000;
let env;

// Prepara un entorno aislado con las reglas que se van a comprobar.
before(async () => {
    env = await initializeTestEnvironment({
        projectId: "demo-tinkuy-integration",
        firestore: { rules: readFileSync("firestore.proposals.rules", "utf8") },
    });
    await env.withSecurityRulesDisabled(async (context) => {
        await setDoc(doc(context.firestore(), "categories/textiles"), { name: "Textiles" });
    });
});
// Cierra el entorno de prueba y libera los recursos del emulador.
after(async () => { await env?.cleanup(); });

// Crea un cliente de Firestore autenticado con la identidad del escenario.
function account(uid) {
    return env.authenticatedContext(uid).firestore();
}

// Comprueba permisos, participantes, identificadores y precios de los documentos comerciales.
test("commercial documents enforce owner, participant, path identity and amounts", async () => {
    const buyer = account("buyer");
    const producer = account("producer");
    const outsider = account("outsider");
    const productPath = `products/${productId}`;
    const product = {
        id: productId, ownerId: "producer", categoryId: "textiles", name: "Tejido",
        description: "", priceCents: 2550, stock: 3, unit: "unidad", isActive: true,
        updatedAt: serverTimestamp(), catalogVersion: 1,
    };
    await assertFails(setDoc(doc(buyer, productPath), product));
    await assertSucceeds(setDoc(doc(producer, productPath), product));
    await assertFails(updateDoc(doc(producer, productPath), { stock: 1, updatedAt: serverTimestamp() }));
    const requestPath = `quoteRequests/${requestId}`;
    const request = {
        id: requestId, buyerId: "buyer", producerId: "producer", productId, quantity: 2,
        details: "", status: "PENDING", activeProposalId: null, createdAt: timestamp, updatedAt: timestamp,
    };
    await assertFails(setDoc(doc(buyer, requestPath), { ...request, producerId: "outsider" }));
    await assertSucceeds(setDoc(doc(buyer, requestPath), request));
    await assertFails(getDoc(doc(outsider, requestPath)));
    await assertSucceeds(getDoc(doc(producer, requestPath)));
    const proposalPath = `proposals/${proposalId}`;
    const proposal = {
        id: proposalId, requestId, buyerId: "buyer", producerId: "producer",
        unitPriceCents: 2550, totalCents: 5100, estimatedDays: 2, validUntil: "2099-01-01",
        expiresAt: Timestamp.fromDate(new Date("2099-01-02T05:00:00Z")),
        status: "PENDING", createdAt: timestamp, updatedAt: timestamp,
    };
    // Prepara la referencia y los datos de vínculo que se muestran en el informe.
    const link = (data) => {
        const batch = writeBatch(producer);
        batch.set(doc(producer, proposalPath), data);
        batch.update(doc(producer, requestPath), { activeProposalId: proposalId, status: "PROPOSED" });
        return batch.commit();
    };
    await assertFails(link({ ...proposal, totalCents: 1 }));
    await assertFails(setDoc(doc(producer, proposalPath), proposal));
    await assertSucceeds(link(proposal));
    await assertFails(getDoc(doc(outsider, proposalPath)));
    await assertFails(updateDoc(doc(buyer, proposalPath), { status: "ACCEPTED" }));
    await assertFails(setDoc(doc(buyer, "orders/forged"), { buyerId: "buyer", status: "CONFIRMED" }));
});

// Comprueba la cantidad, la identidad de la línea y la separación del carrito por cuenta.
test("cart lines have path identity, bounded quantity and account isolation", async () => {
    const path = `users/buyer/cartItems/${productId}`;
    const buyer = account("buyer");
    const line = { id: productId, userId: "buyer", productId, quantity: 1, updatedAt: timestamp };
    await assertFails(setDoc(doc(buyer, path), { ...line, id: requestId }));
    await assertFails(setDoc(doc(buyer, path), { ...line, quantity: 1000 }));
    await assertSucceeds(setDoc(doc(buyer, path), line));
    await assertFails(getDoc(doc(account("outsider"), path)));
    await assertFails(updateDoc(doc(buyer, path), { productId: requestId }));
});
