const assert = require("node:assert/strict");
const { randomUUID } = require("node:crypto");
const host = process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8787";
assert.match(host, /^(localhost|127\.0\.0\.1):[0-9]+$/);
const project = "demo-tinkuy-integration";
const db = `projects/${project}/databases/(default)`;
const url = `http://${host}/v1/${db}/documents`;
const name = path => `${db}/documents/${path}`;
const buyer = "buyer-test";
const producer = "producer-test";

function token(uid) {
    if (uid === "owner") return uid;
    const encode = value => Buffer.from(JSON.stringify(value)).toString("base64url");
    const now = Math.floor(Date.now() / 1000);
    return `${encode({ alg: "none", typ: "JWT" })}.${encode({
        aud: project, iss: `https://securetoken.google.com/${project}`, sub: uid,
        user_id: uid, iat: now, exp: now + 3600, firebase: { sign_in_provider: "custom" },
    })}.`;
}

async function request(uid, method, suffix, body) {
    const response = await fetch(url + suffix, {
        method, headers: { authorization: `Bearer ${token(uid)}`, "Content-Type": "application/json" },
        body: body === undefined ? undefined : JSON.stringify(body),
        signal: AbortSignal.timeout(25000),
    });
    return { status: response.status, data: await response.json() };
}

function value(input) {
    if (input === null) return { nullValue: null };
    if (input instanceof Date) return { timestampValue: input.toISOString() };
    switch (typeof input) {
        case "number": return { integerValue: String(input) };
        case "string": return { stringValue: input };
        case "boolean": return { booleanValue: input };
        default: return Array.isArray(input)
            ? { arrayValue: { values: input.map(value) } }
            : { mapValue: { fields: fields(input) } };
    }
}

function fields(data) {
    return Object.fromEntries(Object.entries(data).map(([key, input]) => [key, value(input)]));
}

function write(path, data, { create = false, patch = false, server = [], version } = {}) {
    const operation = { update: { name: name(path), fields: fields(data) } };
    if (create) operation.currentDocument = { exists: false };
    if (version) operation.currentDocument = { updateTime: version };
    if (patch) operation.updateMask = { fieldPaths: Object.keys(data) };
    if (server.length) operation.updateTransforms = server.map(fieldPath => ({ fieldPath, setToServerValue: "REQUEST_TIME" }));
    return operation;
}

async function expect(result, status) {
    const response = await result;
    assert.equal(response.status, status, JSON.stringify(response.data));
    return response.data;
}

const commit = (uid, writes, transaction) =>
    request(uid, "POST", ":commit", { writes, ...(transaction ? { transaction } : {}) });
const read = (uid, path) => expect(request(uid, "GET", `/${path}`), 200);
async function transactionRead(uid, transaction, path) {
    const result = await expect(request(uid, "POST", ":batchGet", { transaction, documents: [name(path)] }), 200);
    return (Array.isArray(result) ? result[0] : result).found;
}

async function fixture(stock, uid = buyer, quantity = 2) {
    const item = randomUUID();
    const product = { id: randomUUID(), ownerId: producer, name: "Tejido", priceCents: 2550, stock, isActive: true };
    const cart = { id: item, userId: uid, productId: product.id, quantity, updatedAt: Date.now() };
    await expect(commit("owner", [write(`products/${product.id}`, product), write(`users/${uid}/cartItems/${item}`, cart)]), 200);
    return { product, cart };
}

function purchase({ product, cart }, { id = randomUUID(), offer, quote, overrides, price = product.priceCents } = {}) {
    const order = {
        id, buyerId: cart.userId, producerId: product.ownerId, sourceType: offer ? "PROPOSAL" : "CART",
        sourceId: offer ?? cart.id, status: "PENDING", lastEventId: randomUUID(),
        items: [{ productId: product.id, productName: product.name, quantity: cart.quantity, unitPriceCents: price }],
        totalCents: price * cart.quantity, ...overrides,
    };
    const orderPath = `orders/${order.id}`;
    const claim = `users/${order.buyerId}/orderOperations/${order.sourceType}_${order.sourceId}`;
    const writes = [
        write(orderPath, order, { create: true, server: ["createdAt", "updatedAt"] }),
        write(`products/${product.id}`, { stock: product.stock - cart.quantity, stockOrderId: id }, { patch: true }),
        write(claim, { orderId: id }, { create: true }),
        write(`${orderPath}/events/${order.lastEventId}`,
            { actorId: order.buyerId, fromStatus: null, toStatus: "PENDING" }, { create: true, server: ["createdAt"] }),
        ...(offer ? [
            write(`proposals/${offer}`, { status: "ACCEPTED", orderId: id }, { patch: true }),
            write(`quoteRequests/${quote}`, { status: "ACCEPTED", orderId: id }, { patch: true }),
        ] : [{ delete: name(`users/${cart.userId}/cartItems/${cart.id}`) }]),
    ];
    return { id, order, orderPath, claim, writes };
}

async function placeCartOrder(fixture, id) {
    const uid = fixture.cart.userId;
    const claim = `users/${uid}/orderOperations/CART_${fixture.cart.id}`;
    for (let attempt = 0; attempt < 3; attempt++) {
        const { transaction } = await expect(request(uid, "POST", ":beginTransaction", {}), 200);
        const claimed = await transactionRead(uid, transaction, claim);
        if (claimed) {
            await request(uid, "POST", ":rollback", { transaction });
            assert.equal(claimed.fields.orderId.stringValue, id);
            return id;
        }
        const listed = await transactionRead(uid, transaction, `products/${fixture.product.id}`);
        const remaining = Number(listed.fields.stock.integerValue);
        if (remaining < fixture.cart.quantity) {
            await request(uid, "POST", ":rollback", { transaction });
            return null;
        }
        const pending = purchase({ ...fixture, product: { ...fixture.product, stock: remaining } }, { id });
        const result = await commit(uid, pending.writes, transaction);
        if (result.status === 200) return id;
        if (result.data.error?.status !== "ABORTED") throw Error(JSON.stringify(result.data));
    }
    throw Error("Reintentos agotados");
}

function transition(order, fromStatus, toStatus, actorId, stockWrite) {
    const eventId = randomUUID();
    return [
        write(order.orderPath, { status: toStatus, lastEventId: eventId },
            { patch: true, server: ["updatedAt"] }),
        write(`${order.orderPath}/events/${eventId}`, { actorId, fromStatus, toStatus },
            { create: true, server: ["createdAt"] }),
        ...(stockWrite ? [stockWrite] : []),
    ];
}

async function proposalFixture(expiry) {
    const base = await fixture(3);
    const quote = randomUUID();
    const offer = randomUUID();
    const validUntil = new Date(expiry.getTime() - 3600000).toISOString().slice(0, 10);
    const quoteDocument = {
        id: quote, buyerId: buyer, producerId: producer, productId: base.product.id, quantity: 2,
        details: "", status: "PENDING", createdAt: Date.now(), updatedAt: Date.now(),
    };
    quoteDocument.updatedAt = quoteDocument.createdAt;
    await expect(commit(buyer, [write(`quoteRequests/${quote}`, quoteDocument, { create: true })]), 200);
    const offerDocument = {
        id: offer, requestId: quote, buyerId: buyer, producerId: producer, status: "PENDING", validUntil,
        expiresAt: expiry, unitPriceCents: 2400, totalCents: 4800, estimatedDays: 2, createdAt: Date.now(),
    };
    offerDocument.updatedAt = offerDocument.createdAt;
    await expect(commit(expiry < new Date() ? "owner" : producer,
        [write(`proposals/${offer}`, offerDocument, { create: true })]), 200);
    return { base, quote, offer };
}

async function main() {
    const base = await fixture(3);
    const order = purchase(base);
    await expect(commit(buyer, order.writes.filter((_, index) => index !== 1)), 403);
    await expect(commit(buyer, [order.writes[1]]), 403);
    await expect(commit(buyer, [order.writes[0]]), 403);
    await expect(commit(buyer, purchase(base, { price: 1 }).writes), 403);
    await expect(commit(buyer, purchase(base, { overrides: { producerId: "forged" } }).writes), 403);
    const multiple = purchase(base, { overrides: { items: [...order.order.items, ...order.order.items] } });
    await expect(commit(buyer, multiple.writes), 403);
    await expect(commit("outsider", order.writes), 403);
    const insufficient = await fixture(1);
    await expect(commit(buyer, purchase(insufficient).writes), 403);

    assert.equal(await placeCartOrder(base, order.id), order.id);
    assert.equal(await placeCartOrder(base, order.id), order.id);
    assert.equal((await read(buyer, `products/${base.product.id}`)).fields.stock.integerValue, "1");
    await expect(commit(buyer, [write(`${order.orderPath}/events/${order.order.lastEventId}`,
        { toStatus: "DELIVERED" }, { patch: true })]), 403);
    await expect(commit(buyer, [write(order.orderPath, { producerId: "forged" }, { patch: true })]), 403);
    await expect(commit(buyer, transition(order, "PENDING", "CONFIRMED", buyer)), 403);
    await expect(commit(buyer, transition(order, "PENDING", "CANCELED", buyer)), 403);
    await expect(commit(producer, transition(order, "PENDING", "CONFIRMED", producer)), 200);
    assert.equal((await read(buyer, `products/${base.product.id}`)).fields.stock.integerValue, "1");
    const restock = write(`products/${base.product.id}`, { stock: 3, stockOrderId: order.id }, { patch: true });
    await expect(commit(buyer, transition(order, "CONFIRMED", "CANCELED", buyer, restock)), 200);
    await expect(commit(buyer, [restock]), 403);
    await expect(commit(buyer, transition(order, "CONFIRMED", "CANCELED", buyer, restock)), 403);
    assert.equal((await read(buyer, `products/${base.product.id}`)).fields.stock.integerValue, "3");

    const limited = await fixture(2);
    const secondCart = { ...limited.cart, id: randomUUID(), userId: "second-buyer" };
    await expect(commit("owner", [write(`users/${secondCart.userId}/cartItems/${secondCart.id}`, secondCart)]), 200);
    const concurrent = await Promise.all([
        placeCartOrder(limited, randomUUID()),
        placeCartOrder({ product: limited.product, cart: secondCart }, randomUUID()),
    ]);
    assert.equal(concurrent.filter(Boolean).length, 1);

    const valid = await proposalFixture(new Date("2099-01-02T05:00:00Z"));
    const acceptance = purchase(valid.base, { offer: valid.offer, quote: valid.quote, price: 2400 });
    await expect(commit(buyer, acceptance.writes), 200);
    await expect(commit(buyer, purchase(valid.base, { offer: valid.offer, quote: valid.quote, price: 2400 }).writes), 403);
    const old = await proposalFixture(new Date("2000-01-02T05:00:00Z"));
    await expect(commit(buyer, purchase(old.base, { offer: old.offer, quote: old.quote, price: 2400 }).writes), 403);
    const invalidExpiryId = randomUUID();
    const createdAt = Date.now();
    await expect(commit(producer, [write(`proposals/${invalidExpiryId}`, {
        id: invalidExpiryId, requestId: old.quote, buyerId: buyer, producerId: producer,
        status: "PENDING", validUntil: "2099-01-01", expiresAt: new Date("2099-01-02T00:00:00Z"),
        unitPriceCents: 2400, totalCents: 4800, estimatedDays: 2, createdAt, updatedAt: createdAt,
    }, { create: true })]), 403);
    console.log("Spark: reserva, concurrencia, idempotencia, importes, participantes, propuestas y reposición verificados.");
}

main().catch(error => { console.error(error); process.exitCode = 1; });
