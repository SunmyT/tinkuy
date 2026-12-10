const assert = require("node:assert/strict");
const { randomUUID } = require("node:crypto");
const host = process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8787";
assert.match(host, /^(localhost|127\.0\.0\.1):[0-9]+$/);
const project = "demo-tinkuy-integration";
const db = `projects/${project}/databases/(default)`;
const url = `http://${host}/v1/${db}/documents`;
const name = path => `${db}/documents/${path}`;
const buyer = "buyer-" + randomUUID();
const producer = "producer-" + randomUUID();

function token(uid) {
    if (uid === "owner") return uid;
    const encode = value => Buffer.from(JSON.stringify(value)).toString("base64url");
    const now = Math.floor(Date.now() / 1000);
    return `${encode({ alg: "none", typ: "JWT" })}.${encode({
        aud: project, iss: `https://securetoken.google.com/${project}`, sub: uid,
        user_id: uid, email: uid + "@example.test", iat: now, exp: now + 3600, firebase: { sign_in_provider: "custom" },
    })}.`;
}

async function request(uid, method, suffix, body) {
    const response = await fetch(url + suffix, {
        method, headers: { ...(uid ? { authorization: `Bearer ${token(uid)}` } : {}), "Content-Type": "application/json" },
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
    const product = { id: randomUUID(), ownerId: producer, categoryId: "textiles", name: "Tejido",
        description: "", unit: "unidad", priceCents: 2550, stock, isActive: true, catalogVersion: 1,
        updatedAt: new Date() };
    const cart = { id: item, userId: uid, productId: product.id, quantity, updatedAt: Date.now() };
    await expect(commit("owner", [write(`products/${product.id}`, product), write(`users/${uid}/cartItems/${item}`, cart)]), 200);
    return { product, cart };
}

function purchase({ product, cart }, { id = randomUUID(), offer, quote, overrides, price = product.priceCents,
    original = offer ? product.priceCents : null } = {}) {
    const order = {
        id, buyerId: cart.userId, producerId: product.ownerId, sourceType: offer ? "PROPOSAL" : "CART",
        sourceId: offer ?? cart.id, status: "PENDING", lastEventId: randomUUID(),
        items: [{ productId: product.id, productName: product.name, quantity: cart.quantity, unitPriceCents: price,
            ...(original === null ? {} : { originalUnitPriceCents: original }) }],
        totalCents: price * cart.quantity, ...overrides,
    };
    const orderPath = `orders/${order.id}`;
    const claim = `users/${order.buyerId}/orderOperations/${order.sourceType}_${order.sourceId}`;
    const writes = [
        write(orderPath, order, { create: true, server: ["createdAt", "updatedAt"] }),
        write(`products/${product.id}`, { stock: product.stock - cart.quantity, stockOrderId: id,
            reservedStock: (product.reservedStock ?? 0) + cart.quantity }, { patch: true }),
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
        const reservedStock = Number(listed.fields.reservedStock?.integerValue ?? 0);
        const pending = purchase({ ...fixture, product: { ...fixture.product, stock: remaining, reservedStock } }, { id });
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

async function proposalFixture(expiry, validUntil, status = 200, { catalogPrice = 2550, price = 2400,
    original = catalogPrice, admin = false, quantity = 2 } = {}) {
    const base = await fixture(3, buyer, quantity);
    if (catalogPrice !== base.product.priceCents) {
        await expect(commit(producer, [write(`products/${base.product.id}`, { priceCents: catalogPrice },
            { patch: true, server: ["updatedAt"] })]), 200);
        base.product.priceCents = catalogPrice;
    }
    const quote = randomUUID();
    const offer = randomUUID();
    const quoteDocument = {
        id: quote, buyerId: buyer, producerId: producer, productId: base.product.id, quantity,
        details: "", status: "PENDING", activeProposalId: null, createdAt: Date.now(), updatedAt: Date.now(),
    };
    quoteDocument.updatedAt = quoteDocument.createdAt;
    await expect(commit(buyer, [write(`quoteRequests/${quote}`, quoteDocument, { create: true })]), 200);
    const offerDocument = {
        id: offer, requestId: quote, buyerId: buyer, producerId: producer, status: "PENDING", validUntil,
        expiresAt: expiry, unitPriceCents: price, totalCents: quantity * price, estimatedDays: 2, createdAt: Date.now(),
        ...(original === null ? {} : { originalUnitPriceCents: original }),
    };
    offerDocument.updatedAt = offerDocument.createdAt;
    await expect(commit(admin || expiry < new Date() ? "owner" : producer,
        proposalWrites(quote, offerDocument)), status);
    return { base, quote, offer, offerDocument };
}

function proposalWrites(quote, offer) {
    return [
        write(`proposals/${offer.id}`, offer, { create: true }),
        write(`quoteRequests/${quote}`, { status: "PROPOSED", activeProposalId: offer.id }, { patch: true }),
    ];
}

function adjustment(product, id, stock, quantity) {
    return [
        write(`products/${product.id}`, { stock: stock + quantity, lastStockAdjustmentId: id }, { patch: true }),
        write(`products/${product.id}/stockAdjustments/${id}`, { ownerId: producer, quantity },
            { create: true, server: ["createdAt"] }),
    ];
}

async function replenish(product, id, quantity) {
    const path = `products/${product.id}`;
    for (let attempt = 0; attempt < 6; attempt++) {
        const item = await read(producer, path);
        const entry = await request(producer, "GET", `/${path}/stockAdjustments/${id}`);
        if (entry.status === 200) {
            assert.equal(entry.data.fields.quantity.integerValue, String(quantity));
            return;
        }
        assert.equal(entry.status, 404);
        const [update, receipt] = adjustment(product, id, Number(item.fields.stock.integerValue), quantity);
        update.currentDocument = { updateTime: item.updateTime };
        const outcome = await commit(producer, [update, receipt]);
        if (outcome.status === 200) return;
        if (![400, 403, 409].includes(outcome.status)) throw Error(JSON.stringify(outcome));
    }
    throw Error("No se pudo reponer con control de versión");
}

async function acceptanceRegressions() {
    await expect(commit("owner", [write("categories/textiles", {
        id: "textiles", name: "Textiles", isActive: true, updatedAt: Date.now(),
    })]), 200);
    const expiry = new Date("2099-01-01T05:00:00Z");
    const validUntil = "2098-12-31";
    const { base, offer, quote } = await proposalFixture(expiry, validUntil);
    const terms = { offer, quote, price: 2400 };
    const acceptance = purchase(base, terms);
    const productPath = `products/${base.product.id}`;
    const offerPath = `proposals/${offer}`;
    const quotePath = `quoteRequests/${quote}`;
    const stockState = async () => {
        const { fields } = await read(buyer, productPath);
        return [Number(fields.stock.integerValue), Number(fields.reservedStock?.integerValue ?? 0)];
    };

    for (const missing of acceptance.writes.keys()) {
        await expect(commit(buyer, acceptance.writes.filter((_, index) => index !== missing)), 403);
    }
    await expect(commit(producer, acceptance.writes), 403);
    for (const inventory of [{ stock: 2, reservedStock: 2 }, { stock: 1, reservedStock: 1 }]) {
        const writes = acceptance.writes.slice();
        writes[1] = write(productPath, { ...inventory, stockOrderId: acceptance.id }, { patch: true });
        await expect(commit(buyer, writes), 403);
    }
    assert.deepEqual(await stockState(), [3, 0]);
    assert.equal((await read(buyer, offerPath)).fields.status.stringValue, "PENDING");
    assert.equal((await read(buyer, quotePath)).fields.status.stringValue, "PROPOSED");
    await expect(request("owner", "GET", `/${acceptance.orderPath}`), 404);
    await expect(request("owner", "GET", `/${acceptance.claim}`), 404);

    const rival = purchase(base, terms);
    const candidates = [acceptance, rival];
    const results = await Promise.all(candidates.map(candidate => commit(buyer, candidate.writes)));
    assert.deepEqual(results.map(result => result.status).sort(), [200, 403]);
    const winner = candidates[results.findIndex(result => result.status === 200)];
    const loser = candidates.find(candidate => candidate !== winner);
    await expect(request("owner", "GET", `/${loser.orderPath}`), 404);
    for (const path of [offerPath, quotePath]) {
        const { fields } = await read(buyer, path);
        assert.equal(fields.status.stringValue, "ACCEPTED");
        assert.equal(fields.orderId.stringValue, winner.id);
    }
    assert.equal((await read(buyer, winner.claim)).fields.orderId.stringValue, winner.id);
    assert.equal((await read(buyer, `${winner.orderPath}/events/${winner.order.lastEventId}`))
        .fields.fromStatus.nullValue, null);
    assert.deepEqual(await stockState(), [1, 2]);
    await expect(commit(buyer, loser.writes), 403);
    await expect(commit(buyer, [write(winner.claim, { orderId: loser.id })]), 403);
    await expect(commit(buyer, winner.writes.slice(-2)), 403);
    assert.deepEqual(await stockState(), [1, 2]);

    const open = await proposalFixture(expiry, validUntil);
    const current = purchase(open.base, { offer: open.offer, quote: open.quote, price: 2400 });
    const previouslyCreated = new Date("2025-01-01T05:00:00Z");
    for (const historical of [false, true]) {
        await expect(commit("owner", [write(current.orderPath, {
            ...current.order, createdAt: previouslyCreated, updatedAt: previouslyCreated,
            ...(historical ? { createdDate: "2025-01-01" } : {}),
        })]), 200);
        for (const writes of [current.writes.slice(-2), ...current.writes.slice(-2).map(item => [item])]) {
            await expect(commit(buyer, writes), 403);
        }
        await expect(commit(buyer, [current.writes[2]]), 403);
    }
    await expect(commit("owner", [write(`proposals/${open.offer}`, { status: "REPLACED" }, { patch: true })]), 200);
    const linked = { ...open.offerDocument, id: randomUUID() };
    await expect(commit(producer, proposalWrites(open.quote, linked)), 200);
    const displaced = purchase(open.base, { offer: open.offer, quote: open.quote, price: 2400 });
    await expect(commit(buyer, displaced.writes), 403);
    const fresh = purchase(open.base, { offer: linked.id, quote: open.quote, price: 2400 });
    await expect(commit(buyer, fresh.writes), 200);
    assert.equal((await read(buyer, `proposals/${open.offer}`)).fields.status.stringValue, "REPLACED");

    const expired = await proposalFixture(new Date("2000-01-02T05:00:00Z"), "2000-01-01");
    await expect(commit(buyer, purchase(expired.base, { offer: expired.offer, quote: expired.quote, price: 2400 }).writes), 403);
    console.log("Acceptance: partial writes, participants, inventory, concurrent acceptance, reuse, history, replacement and expiry passed.");
}

async function historicalPrices() {
    const expiry = new Date("2099-01-01T05:00:00Z");
    const until = "2098-12-31";
    await proposalFixture(expiry, until, 403, { original: null });
    await proposalFixture(expiry, until, 403, { catalogPrice: 5000, original: 9500 });
    const { base, quote, offer } = await proposalFixture(expiry, until, 200,
        { catalogPrice: 5000, price: 4500, quantity: 1 });
    const productPath = `products/${base.product.id}`;
    const offerPath = `proposals/${offer}`;
    const changeCatalogPrice = (priceCents) => expect(commit(producer, [
        write(productPath, { priceCents }, { patch: true, server: ["updatedAt"] }),
    ]), 200);
    await changeCatalogPrice(9500);
    const assertPrices = (fields) => {
        assert.equal(fields.originalUnitPriceCents.integerValue, "5000");
        assert.equal(fields.unitPriceCents.integerValue, "4500");
    };
    assertPrices((await read(buyer, offerPath)).fields);
    await expect(commit(producer, [write(offerPath, { originalUnitPriceCents: 9500 }, { patch: true })]), 403);
    await expect(commit(buyer, [write(offerPath, { status: "REJECTED", unitPriceCents: 9500 }, { patch: true })]), 403);
    const terms = { offer, quote, price: 4500 };
    for (const original of [9500, null]) {
        await expect(commit(buyer, purchase(base, { ...terms, original }).writes), 403);
    }
    await expect(commit(buyer, purchase(base, { ...terms, price: 5000 }).writes), 403);
    const accepted = purchase(base, terms);
    await expect(commit(buyer, accepted.writes), 200);
    await changeCatalogPrice(12000);
    const order = (await read(buyer, accepted.orderPath)).fields;
    assertPrices(order.items.arrayValue.values[0].mapValue.fields);
    assertPrices((await read(producer, offerPath)).fields);
    assert.equal(order.totalCents.integerValue, "4500");
    await expect(commit(producer, [
        write(accepted.orderPath, { items: [{ ...accepted.order.items[0], originalUnitPriceCents: 12000 }] },
            { patch: true }),
    ]), 403);
    await expect(commit(buyer, purchase(base, terms).writes), 403);
    const listed = (await read(buyer, productPath)).fields;
    assert.equal(listed.stock.integerValue, "2");
    assert.equal(listed.reservedStock.integerValue, "1");

    const legacy = await proposalFixture(expiry, until, 200, { original: null, admin: true });
    const oldTerms = { offer: legacy.offer, quote: legacy.quote, price: 2400 };
    await expect(commit(buyer, purchase(legacy.base, oldTerms).writes), 403);
    const oldOrder = purchase(legacy.base, { ...oldTerms, original: null });
    await expect(commit(buyer, oldOrder.writes), 200);
    assert.equal((await read(buyer, oldOrder.orderPath)).fields.items.arrayValue.values[0]
        .mapValue.fields.originalUnitPriceCents, undefined);
    await expect(commit(producer, transition(oldOrder, "PENDING", "CONFIRMED", producer)), 200);

    const direct = await fixture(3);
    await expect(commit(buyer, purchase(direct, { original: direct.product.priceCents }).writes), 403);
    await expect(commit(buyer, purchase(direct).writes), 200);
    console.log("Historical prices: verified issuance, immutable snapshots, legacy acceptance and no direct-purchase discount.");
}

async function quoteQuantityRegressions() {
    const expiry = new Date("2099-01-01T05:00:00Z");
    const validUntil = "2098-12-31";
    const stockTwo = await fixture(2, buyer, 2);
    const quoteId = randomUUID();
    const quotePath = `quoteRequests/${quoteId}`;
    const quoteDocument = quantity => ({ id: quoteId, buyerId: buyer, producerId: producer,
        productId: stockTwo.product.id, quantity, details: "", status: "PENDING", activeProposalId: null,
        createdAt: Date.now(), updatedAt: Date.now() });
    await expect(commit(buyer, [write(quotePath, quoteDocument(3), { create: true })]), 403);
    await expect(commit(buyer, [write(quotePath, quoteDocument(2), { create: true })]), 200);
    const legacyQuote = randomUUID();
    const legacyAt = Date.now();
    await expect(commit("owner", [write(`quoteRequests/${legacyQuote}`, { ...quoteDocument(3),
        id: legacyQuote, createdAt: legacyAt, updatedAt: legacyAt }, { create: true })]), 200);
    const excessiveOfferId = randomUUID();
    const excessiveOffer = { id: excessiveOfferId, requestId: legacyQuote, buyerId: buyer, producerId: producer,
        status: "PENDING", validUntil: "2098-12-31", expiresAt: new Date("2099-01-01T05:00:00Z"),
        unitPriceCents: 2400, originalUnitPriceCents: 2550, totalCents: 7200, estimatedDays: 2,
        details: "", createdAt: legacyAt, updatedAt: legacyAt };
    await expect(commit(producer, proposalWrites(legacyQuote, excessiveOffer)), 403);
    const proposalId = randomUUID();
    const offer = { id: proposalId, requestId: quoteId, buyerId: buyer, producerId: producer,
        status: "PENDING", validUntil, expiresAt: expiry, unitPriceCents: 2400,
        originalUnitPriceCents: 2550, totalCents: 4800, estimatedDays: 2, details: "",
        createdAt: Date.now() };
    offer.updatedAt = offer.createdAt;
    await expect(commit(producer, proposalWrites(quoteId, offer)), 200);
    const order = purchase({ ...stockTwo, cart: { ...stockTwo.cart, quantity: 2 } },
        { offer: proposalId, quote: quoteId, price: 2400 });
    const stockPath = `products/${stockTwo.product.id}`;
    await expect(commit(producer, [write(stockPath, { stock: 1 }, { patch: true })]), 403);
    // A producer may legitimately reserve/reduce availability through another commercial order.
    const concurrentCart = { ...stockTwo.cart, quantity: 1, updatedAt: Date.now() };
    const competitor = { ...stockTwo, cart: concurrentCart };
    await expect(commit(buyer, [write(`users/${buyer}/cartItems/${concurrentCart.id}`, concurrentCart,
        { patch: true })]), 200);
    const competingOrder = purchase(competitor);
    await expect(commit(buyer, competingOrder.writes), 200);
    await expect(commit(buyer, order.writes), 403);
    assert.equal((await read(buyer, stockPath)).fields.stock.integerValue, "1");
    assert.equal((await read(buyer, `proposals/${proposalId}`)).fields.status.stringValue, "PENDING");
    assert.equal((await read(buyer, quotePath)).fields.status.stringValue, "PROPOSED");
    await expect(request(buyer, "GET", `/${order.claim}`), 404);
    console.log("Quote quantity: rejects request above stock and stale acceptance; allows quantity within stock.");
}

async function main() {
    if (process.argv.includes("--quantity-only")) return quoteQuantityRegressions();
    if (process.argv.includes("--acceptance-only")) {
        await acceptanceRegressions();
        return historicalPrices();
    }
    const profilePath = `users/${buyer}`;
    const profile = { uid: buyer, names: "Ana", surnames: "Pérez", email: buyer + "@example.test", phone: "" };
    const profileWrite = write(profilePath, profile, { create: true, server: ["createdAt", "updatedAt"] });
    await expect(commit(producer, [profileWrite]), 403);
    await expect(commit(buyer, [profileWrite]), 200);
    await read(buyer, profilePath);
    await expect(request(producer, "GET", `/${profilePath}`), 403);
    await expect(commit(buyer, [write(profilePath, { email: "forged@example.test" },
        { patch: true, server: ["updatedAt"] })]), 403);
    await expect(commit("owner", [write(profilePath, { legacyNote: "preservar" }, { patch: true })]), 200);
    await expect(commit(buyer, [write(profilePath, { phone: "123" }, { patch: true, server: ["updatedAt"] })]), 200);
    await expect(commit(buyer, [write(profilePath, { legacyNote: "alterado" },
        { patch: true, server: ["updatedAt"] })]), 403);

    const categoryPath = "categories/textiles";
    await expect(commit("owner", [write(categoryPath, { id: "textiles", name: "Textiles", description: "",
        isActive: true, updatedAt: Date.now() })]), 200);
    await read(buyer, categoryPath);
    await expect(request(null, "GET", `/${categoryPath}`), 403);
    await expect(commit(producer, [write(categoryPath, { isActive: false }, { patch: true })]), 403);
    const id = randomUUID();
    const productPath = `products/${id}`;
    const product = { id, ownerId: producer, categoryId: "textiles", name: "Tejido", description: "",
        priceCents: 2550, stock: 3, unit: "unidad", isActive: true };
    const productWrite = write(productPath, product, { create: true, server: ["updatedAt"] });
    await expect(commit(buyer, [productWrite]), 403);
    await expect(commit(producer, [productWrite]), 200);
    await expect(commit(producer, [write(productPath, { stock: 9 }, { patch: true, server: ["updatedAt"] })]), 403);
    await expect(commit(producer, [write(productPath, { ownerId: buyer }, { patch: true, server: ["updatedAt"] })]), 403);
    await expect(commit("owner", [write(productPath, { legacyNote: "preservar" }, { patch: true })]), 200);
    await expect(commit(producer, [write(productPath, { description: "Tejido a mano" },
        { patch: true, server: ["updatedAt"] })]), 200);

    const cartId = randomUUID();
    const cartPath = `users/${buyer}/cartItems/${cartId}`;
    const line = { id: cartId, userId: buyer, productId: id, quantity: 1, updatedAt: Date.now() };
    await expect(commit(buyer, [write(cartPath, { ...line, quantity: 1000 })]), 403);
    await expect(commit(buyer, [write(cartPath, line)]), 200);
    await expect(request(producer, "GET", `/${cartPath}`), 403);
    await expect(commit(producer, [{ delete: name(cartPath) }]), 403);
    await expect(commit(buyer, [write(cartPath, { productId: randomUUID() }, { patch: true })]), 403);
    await expect(commit(buyer, [{ delete: name(cartPath) }]), 200);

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
    const oversized = await fixture(13, buyer, 15);
    const failed = purchase(oversized);
    const oversizedPath = `products/${oversized.product.id}`;
    const oversizedCart = `users/${buyer}/cartItems/${oversized.cart.id}`;
    await expect(commit(buyer, failed.writes), 403);
    await expect(request(buyer, "GET", `/${failed.claim}`), 404);
    assert.equal((await read(buyer, oversizedCart)).fields.quantity.integerValue, "15");
    assert.equal((await read(buyer, oversizedPath)).fields.stock.integerValue, "13");
    const independent = await fixture(3);
    assert.ok(await placeCartOrder(independent, randomUUID()));
    const fixed = { ...oversized, cart: { ...oversized.cart, quantity: 2, updatedAt: Date.now() } };
    await expect(commit(buyer, [write(oversizedCart, fixed.cart)]), 200);
    assert.equal(await placeCartOrder(fixed, failed.id), failed.id);
    assert.equal(await placeCartOrder(fixed, failed.id), failed.id);
    assert.equal((await read(buyer, oversizedPath)).fields.stock.integerValue, "11");
    const restore = write(oversizedPath, { stock: 13, reservedStock: 0, stockOrderId: failed.id }, { patch: true });
    await expect(commit(buyer, transition(failed, "PENDING", "CANCELED", buyer, restore)), 200);
    await expect(commit(buyer, transition(failed, "PENDING", "CANCELED", buyer, restore)), 403);
    assert.equal((await read(buyer, oversizedPath)).fields.stock.integerValue, "13");
    assert.equal((await read(buyer, oversizedPath)).fields.reservedStock.integerValue, "0");
    await expect(commit(producer, [write(oversizedPath, { isActive: false }, { patch: true, server: ["updatedAt"] })]), 200);
    await expect(commit(buyer, [write(oversizedPath, { isActive: true }, { patch: true, server: ["updatedAt"] })]), 403);
    await expect(commit(producer, [write(oversizedPath, { isActive: true }, { patch: true, server: ["updatedAt"] })]), 200);
    assert.equal((await read(buyer, oversizedPath)).fields.stock.integerValue, "13");
    const unverified = await fixture(3);
    const { catalogVersion, ...unverifiedProduct } = unverified.product;
    await expect(commit("owner", [write(`products/${unverifiedProduct.id}`, unverifiedProduct)]), 200);
    await expect(commit(buyer, purchase(unverified).writes), 403);
    for (const missing of ["catalogVersion", "stock", "unit", "updatedAt"]) {
        const sample = await fixture(3);
        const incomplete = { ...sample.product };
        delete incomplete[missing];
        const productPath = `products/${incomplete.id}`;
        await expect(commit("owner", [write(productPath, incomplete)]), 200);
        const id = randomUUID();
        const createdAt = Date.now();
        await expect(commit(buyer, [write(`quoteRequests/${id}`, { id, buyerId: buyer, producerId: producer,
            productId: incomplete.id, quantity: 1, details: "", status: "PENDING", createdAt, updatedAt: createdAt },
        { create: true })]), 403);
        await expect(commit(buyer, purchase(sample).writes), 403);
        assert.deepEqual((await read(buyer, productPath)).fields, fields(incomplete));
        await read(buyer, `users/${buyer}/cartItems/${sample.cart.id}`);
    }
    const regularized = await fixture(3);
    const oldProductPath = `products/legacy-textil-${randomUUID()}`;
    regularized.product.id = oldProductPath.split("/").at(-1);
    regularized.cart.productId = regularized.product.id;
    await expect(commit("owner", [write(oldProductPath, regularized.product),
        write(`users/${buyer}/cartItems/${regularized.cart.id}`, regularized.cart)]), 200);
    await expect(commit(buyer, purchase(regularized).writes), 200);

    assert.equal(await placeCartOrder(base, order.id), order.id);
    await expect(commit(buyer, [write(`users/${buyer}/cartItems/${base.cart.id}`, base.cart)]), 403);
    assert.equal(await placeCartOrder(base, order.id), order.id);
    assert.equal((await read(buyer, `products/${base.product.id}`)).fields.stock.integerValue, "1");
    await expect(commit(buyer, [write(`${order.orderPath}/events/${order.order.lastEventId}`,
        { toStatus: "DELIVERED" }, { patch: true })]), 403);
    await expect(commit(buyer, [write(order.orderPath, { producerId: "forged" }, { patch: true })]), 403);
    await expect(commit(buyer, transition(order, "PENDING", "CONFIRMED", buyer)), 403);
    await expect(commit(buyer, transition(order, "PENDING", "CANCELED", buyer)), 403);
    await expect(commit(producer, transition(order, "PENDING", "CONFIRMED", producer)), 200);
    assert.equal((await read(buyer, `products/${base.product.id}`)).fields.stock.integerValue, "1");
    const restock = write(`products/${base.product.id}`, { stock: 3, stockOrderId: order.id, reservedStock: 0 }, { patch: true });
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

    const valid = await proposalFixture(new Date("2099-01-01T05:00:00Z"), "2098-12-31");
    await proposalFixture(new Date("2099-03-01T05:00:00Z"), "2099-02-28");
    await proposalFixture(new Date("2099-03-01T05:00:00Z"), "2099-03-01", 403);
    await proposalFixture(new Date("2096-03-01T05:00:00Z"), "2096-02-29");
    const acceptance = purchase(valid.base, { offer: valid.offer, quote: valid.quote, price: 2400 });
    await expect(commit(buyer, acceptance.writes), 200);
    await expect(commit(buyer, purchase(valid.base, { offer: valid.offer, quote: valid.quote, price: 2400 }).writes), 403);
    const old = await proposalFixture(new Date("2000-01-02T05:00:00Z"), "2000-01-01");
    await expect(commit(buyer, purchase(old.base, { offer: old.offer, quote: old.quote, price: 2400 }).writes), 403);
    const invalidExpiryId = randomUUID();
    const createdAt = Date.now();
    await expect(commit(producer, [write(`proposals/${invalidExpiryId}`, {
        id: invalidExpiryId, requestId: old.quote, buyerId: buyer, producerId: producer,
        status: "PENDING", validUntil: "2099-01-01", expiresAt: new Date("2099-01-02T00:00:00Z"),
        unitPriceCents: 2400, totalCents: 4800, estimatedDays: 2, createdAt, updatedAt: createdAt,
    }, { create: true })]), 403);
    const withoutExpiry = { ...valid.offerDocument, id: randomUUID(), status: "PENDING" };
    delete withoutExpiry.expiresAt;
    await expect(commit("owner", [write(`proposals/${withoutExpiry.id}`, withoutExpiry)]), 200);
    await read(buyer, `proposals/${withoutExpiry.id}`);
    await expect(commit(buyer, [write(`proposals/${withoutExpiry.id}`, { status: "REJECTED" }, { patch: true })]), 403);

    const retry = await proposalFixture(new Date("2099-01-01T05:00:00Z"), "2098-12-31");
    const replacement = { ...retry.offerDocument, id: randomUUID(), details: "Tejido a medida" };
    await expect(commit(producer, proposalWrites(retry.quote, replacement)), 403);
    await expect(commit(buyer, [write(`proposals/${retry.offer}`, { status: "REJECTED" }, { patch: true })]), 200);
    await expect(commit(producer, proposalWrites(retry.quote, { ...replacement, details: "a".repeat(1001) })), 403);
    // An unsent operation keeps its UUID across a simulated loss of connectivity.
    const offline = new AbortController();
    offline.abort();
    await assert.rejects(fetch(`${url}:commit`, {
        method: "POST", headers: { authorization: `Bearer ${token(producer)}`, "content-type": "application/json" },
        body: JSON.stringify({ writes: proposalWrites(retry.quote, replacement) }),
        signal: offline.signal,
    }), { name: "AbortError" });
    assert.equal((await read(buyer, `quoteRequests/${retry.quote}`)).fields.activeProposalId.stringValue, retry.offer);
    const competing = await Promise.all([
        commit(producer, proposalWrites(retry.quote, replacement)),
        commit(producer, proposalWrites(retry.quote, { ...replacement, id: randomUUID() })),
    ]);
    assert.equal(competing.filter(result => result.status === 200).length, 1);
    const linked = (await read(buyer, `quoteRequests/${retry.quote}`)).fields.activeProposalId.stringValue;
    assert.equal((await read(buyer, `proposals/${linked}`)).fields.details.stringValue, replacement.details);
    await expect(commit(producer, proposalWrites(retry.quote, { ...replacement, id: linked })), 403);
    await expect(commit(buyer, purchase(retry.base, { offer: retry.offer, quote: retry.quote, price: 2400 }).writes), 403);
    const lifecycle = purchase(retry.base, { offer: linked, quote: retry.quote, price: 2400 });
    await expect(commit(buyer, lifecycle.writes), 200);
    const lifecycleStock = `products/${retry.base.product.id}`;
    const stockState = async () => {
        const item = (await read(producer, lifecycleStock)).fields;
        return [Number(item.stock.integerValue), Number(item.reservedStock.integerValue)];
    };
    assert.deepEqual(await stockState(), [1, 2]);
    assert.equal((await read(buyer, lifecycle.claim)).fields.orderId.stringValue, lifecycle.id);
    await expect(commit(buyer, purchase(retry.base, { offer: linked, quote: retry.quote, price: 2400 }).writes), 403);
    await expect(commit(buyer, transition(lifecycle, "PENDING", "CONFIRMED", buyer)), 403);
    await expect(commit(producer, transition(lifecycle, "PENDING", "CONFIRMED", producer)), 200);
    assert.deepEqual(await stockState(), [1, 2]);
    const consume = write(lifecycleStock, { reservedStock: 0, stockOrderId: lifecycle.id }, { patch: true });
    await expect(commit(producer, transition(lifecycle, "CONFIRMED", "IN_PRODUCTION", producer, consume)), 200);
    assert.deepEqual(await stockState(), [1, 0]);
    await expect(commit(producer, transition(lifecycle, "IN_PRODUCTION", "SHIPPED", producer)), 200);
    await expect(commit(producer, transition(lifecycle, "SHIPPED", "DELIVERED", producer)), 403);
    await expect(commit(buyer, transition(lifecycle, "SHIPPED", "DELIVERED", buyer)), 200);
    assert.deepEqual(await stockState(), [1, 0]);
    for (const participant of [buyer, producer]) {
        assert.equal((await read(participant, lifecycle.orderPath)).fields.status.stringValue, "DELIVERED");
        const events = await expect(request(participant, "GET", `/${lifecycle.orderPath}/events`), 200);
        const sorted = events.documents.sort((a, b) =>
            a.fields.createdAt.timestampValue.localeCompare(b.fields.createdAt.timestampValue));
        assert.deepEqual(sorted.map(event => event.fields.toStatus.stringValue),
            ["PENDING", "CONFIRMED", "IN_PRODUCTION", "SHIPPED", "DELIVERED"]);
        assert.deepEqual(sorted.map(event => event.fields.actorId.stringValue),
            [buyer, producer, producer, producer, buyer]);
    }
    await expect(commit(producer, proposalWrites(retry.quote, { ...replacement, id: randomUUID() })), 403);
    await expect(commit(producer, proposalWrites(old.quote, {
        ...replacement, id: randomUUID(), requestId: old.quote,
    })), 200);

    const historicalOffer = await proposalFixture(new Date("2099-01-01T05:00:00Z"), "2098-12-31");
    const legacyDoc = (await read(buyer, `quoteRequests/${historicalOffer.quote}`)).fields;
    assert.equal(legacyDoc.activeProposalId.stringValue, historicalOffer.offer);
    const superseded = { ...historicalOffer.offerDocument, id: randomUUID(), status: "REPLACED" };
    await expect(commit("owner", [write(`proposals/${superseded.id}`, superseded)]), 200);
    await expect(commit(buyer,
        purchase(historicalOffer.base, { offer: superseded.id, quote: historicalOffer.quote, price: 2400 }).writes), 403);
    const unreviewed = randomUUID();
    await expect(commit("owner", [write(`quoteRequests/${unreviewed}`, {
        id: unreviewed, buyerId: buyer, producerId: producer, productId: historicalOffer.base.product.id,
        quantity: 2, details: "", status: "PENDING", createdAt: Date.now(), updatedAt: Date.now(),
    })]), 200);
    await expect(commit(producer, proposalWrites(unreviewed, {
        ...replacement, id: randomUUID(), requestId: unreviewed,
    })), 403);

    const inventory = await fixture(8);
    const opId = randomUUID();
    const writes = adjustment(inventory.product, opId, 8, 3);
    await expect(commit(producer, [writes[0]]), 403);
    await expect(commit(producer, [writes[1]]), 403);
    await expect(commit(buyer, writes), 403);
    const inventoryOrder = await Promise.all([
        replenish(inventory.product, opId, 3),
        replenish(inventory.product, randomUUID(), 5),
        placeCartOrder(inventory, randomUUID()),
    ]).then(results => results[2]);
    assert.ok(inventoryOrder);
    await replenish(inventory.product, opId, 3);
    const path = `products/${inventory.product.id}`;
    assert.equal((await read(buyer, path)).fields.stock.integerValue, "14");
    const pending = { orderPath: `orders/${inventoryOrder}` };
    const cancellation = async () => {
        for (let attempt = 0; attempt < 5; attempt++) {
            const current = await read(buyer, path);
            const update = write(path, { stock: Number(current.fields.stock.integerValue) + 2,
                stockOrderId: inventoryOrder, reservedStock: 0 },
                { patch: true, version: current.updateTime });
            const result = await commit(buyer, transition(pending, "PENDING", "CANCELED", buyer, update));
            if (result.status === 200) return;
            assert.ok([400, 403, 409].includes(result.status), JSON.stringify(result));
        }
        throw Error("No se pudo cancelar con control de versión");
    };
    await Promise.all([cancellation(), replenish(inventory.product, randomUUID(), 7)]);
    assert.equal((await read(buyer, path)).fields.stock.integerValue, "23");
    const capped = await fixture(2147483647);
    const cappedOrder = purchase(capped);
    await expect(commit(buyer, cappedOrder.writes), 200);
    await expect(commit(producer, adjustment(capped.product, randomUUID(), 2147483645, 1)), 403);
    await expect(commit(producer, transition(cappedOrder, "PENDING", "CONFIRMED", producer)), 200);
    await expect(commit(producer, transition(cappedOrder, "CONFIRMED", "IN_PRODUCTION", producer)), 403);
    const cappedPath = `products/${capped.product.id}`;
    await expect(commit(producer, transition(cappedOrder, "CONFIRMED", "IN_PRODUCTION", producer,
        write(cappedPath, { reservedStock: 0, stockOrderId: cappedOrder.id }, { patch: true }))), 200);
    await replenish(capped.product, randomUUID(), 2);
    assert.equal((await read(buyer, cappedPath)).fields.stock.integerValue, "2147483647");
    await expect(commit(producer, [write(`${path}/stockAdjustments/${opId}`, { quantity: 4 }, { patch: true })]), 403);
    const legacyId = randomUUID();
    const legacyInventory = await fixture(3);
    const legacyProductPath = `products/${legacyInventory.product.id}`;
    const legacy = { ...order.order, id: legacyId, sourceId: "old-cart", status: "PENDING", createdDate: "2025-10-12",
        items: [{ productId: legacyInventory.product.id, name: "Tejido", quantity: 2, unitPriceCents: 2550 }],
        shippingCents: 0, events: [{ actorId: buyer, from: null, to: "PENDING", createdAt: 1760245200000 }] };
    await expect(commit("owner", [write(`orders/${legacyId}`, legacy),
        write(`users/${buyer}/orderOperations/CART_old-cart`, { orderId: legacyId }),
        write(legacyProductPath, { reservedStock: 2 }, { patch: true })]), 200);
    await read(buyer, `orders/${legacyId}`);
    const query = (uid, collectionId, where) => request(uid, "POST", ":runQuery", {
        structuredQuery: { from: [{ collectionId }], ...(where ? { where } : {}) }
    });
    for (const collection of ["orders", "quoteRequests", "proposals"]) {
        for (const [fieldPath, uid] of [["buyerId", buyer], ["producerId", producer]]) {
            const where = { fieldFilter: { field: { fieldPath }, op: "EQUAL", value: value(uid) } };
            await expect(query(uid, collection, where), 200);
            await expect(query("outsider", collection, where), 403);
        }
        await expect(query(buyer, collection), 403);
    }
    await expect(request("outsider", "GET", `/orders/${legacyId}`), 403);
    const historical = { orderPath: `orders/${legacyId}` };
    await expect(commit(producer, transition(historical, "PENDING", "CONFIRMED", producer)), 403);
    await expect(commit(buyer, transition(historical, "PENDING", "CANCELED", buyer,
        write(legacyProductPath, { stock: 5, reservedStock: 0, stockOrderId: legacyId }, { patch: true }))), 403);
    const historicalInventory = (await read(buyer, legacyProductPath)).fields;
    assert.equal(historicalInventory.stock.integerValue, "3");
    assert.equal(historicalInventory.reservedStock.integerValue, "2");
    assert.equal((await read(buyer, historical.orderPath)).fields.status.stringValue, "PENDING");
    console.log("Firestore: compra, cancelación, concurrencia, reposición, idempotencia, importes, participantes, historial y vigencia.");
}

main().catch(error => { console.error(error); process.exitCode = 1; });
