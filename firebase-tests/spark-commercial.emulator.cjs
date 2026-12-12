const assert = require("node:assert/strict");
const { randomUUID } = require("node:crypto");
const host = process.env.FIRESTORE_EMULATOR_HOST ?? "127.0.0.1:8787";
assert.match(host, /^(localhost|127\.0\.0\.1):[0-9]+$/);
const project = "demo-tinkuy-integration";
const db = `projects/${project}/databases/(default)`;
const url = `http://${host}/v1/${db}/documents`;
// Construye el nombre completo del documento dentro del emulador.
const name = path => `${db}/documents/${path}`;
const buyer = "buyer-" + randomUUID();
const producer = "producer-" + randomUUID();
// Genera un identificador de operación compatible con las reglas comerciales.
const newIntent = () => {
    const id = randomUUID();
    return id.slice(0, 14) + "8" + id.slice(15);
};

// Prepara el token de la identidad simulada que se usará en la petición.
function token(uid) {
    if (uid === "owner") return uid;
    // Codifica los datos que forman las partes del token de prueba.
    const encode = value => Buffer.from(JSON.stringify(value)).toString("base64url");
    const now = Math.floor(Date.now() / 1000);
    return `${encode({ alg: "none", typ: "JWT" })}.${encode({
        aud: project, iss: `https://securetoken.google.com/${project}`, sub: uid,
        user_id: uid, email: uid + "@example.test", iat: now, exp: now + 3600, firebase: { sign_in_provider: "custom" },
    })}.`;
}

// Envía la petición a la API configurada y devuelve su respuesta.
async function request(uid, method, suffix, body) {
    const response = await fetch(url + suffix, {
        method, headers: { ...(uid ? { authorization: `Bearer ${token(uid)}` } : {}), "Content-Type": "application/json" },
        body: body === undefined ? undefined : JSON.stringify(body),
        signal: AbortSignal.timeout(25000),
    });
    return { status: response.status, data: await response.json() };
}

// Convierte un valor de JavaScript a su tipo de Firestore para construir las peticiones de prueba.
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

// Convierte los campos de un objeto al formato que recibe Firestore.
function fields(data) {
    return Object.fromEntries(Object.entries(data).map(([key, input]) => [key, value(input)]));
}

// Construye una escritura con su máscara y precondición cuando corresponden.
function write(path, data, { create = false, patch = false, server = [], version } = {}) {
    const operation = { update: { name: name(path), fields: fields(data) } };
    if (create) operation.currentDocument = { exists: false };
    if (version) operation.currentDocument = { updateTime: version };
    if (patch) operation.updateMask = { fieldPaths: Object.keys(data) };
    if (server.length) operation.updateTransforms = server.map(fieldPath => ({ fieldPath, setToServerValue: "REQUEST_TIME" }));
    return operation;
}

// Comprueba el código de respuesta y devuelve los datos recibidos.
async function expect(result, status) {
    const response = await result;
    assert.equal(response.status, status, JSON.stringify(response.data));
    return response.data;
}

// Envía al servidor las escrituras que deben aplicarse juntas.
const commit = (uid, writes, transaction) =>
    request(uid, "POST", ":commit", { writes, ...(transaction ? { transaction } : {}) });
// Lee un documento y comprueba que la identidad indicada tenga permiso.
const read = (uid, path) => expect(request(uid, "GET", `/${path}`), 200);
// Lee un documento usando la misma transacción de la prueba.
async function transactionRead(uid, transaction, path) {
    const result = await expect(request(uid, "POST", ":batchGet", { transaction, documents: [name(path)] }), 200);
    return (Array.isArray(result) ? result[0] : result).found;
}

// Prepara un producto y su línea de carrito para una compra de prueba.
async function fixture(stock, uid = buyer, quantity = 2, ownerId = producer) {
    const item = newIntent();
    const product = { id: randomUUID(), ownerId, categoryId: "textiles", name: "Tejido",
        description: "", unit: "unidad", priceCents: 2550, stock, isActive: true, catalogVersion: 1,
        updatedAt: new Date() };
    const cart = { id: item, userId: uid, productId: product.id, quantity, updatedAt: Date.now() };
    await expect(commit("owner", [write(`products/${product.id}`, product), write(`users/${uid}/cartItems/${item}`, cart)]), 200);
    return { product, cart };
}

// Construye las escrituras de un pedido con sus cambios de stock, evento y recibo.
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

// Intenta registrar el pedido con reintentos controlados y recupera el recibo si ya existe.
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

// Construye el cambio de estado y el evento correspondiente a la operación.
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

// Prepara la confirmación del pedido y la suma de unidades vendidas de todas sus líneas.
function confirmSales(order) {
    const sales = order.order.items.map(line => write("products/" + line.productId,
        { stockOrderId: order.id, soldUnits: line.quantity }, { patch: true }));
    return transition(order, "PENDING", "CONFIRMED", producer).concat(sales);
}

// Prepara una cotización y una propuesta con las condiciones del caso de prueba.
async function proposalFixture(expiry, validUntil, status = 200, { catalogPrice = 2550, price = 2400,
    original = catalogPrice, admin = false, quantity = 2 } = {}) {
    const base = await fixture(3, buyer, quantity);
    if (catalogPrice !== base.product.priceCents) {
        await expect(commit(producer, [write(`products/${base.product.id}`, { priceCents: catalogPrice },
            { patch: true, server: ["updatedAt"] })]), 200);
        base.product.priceCents = catalogPrice;
    }
    const quote = newIntent();
    const offer = newIntent();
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

// Construye las escrituras necesarias para publicar una propuesta y enlazarla a la solicitud.
function proposalWrites(quote, offer) {
    return [
        write(`proposals/${offer.id}`, offer, { create: true }),
        write(`quoteRequests/${quote}`, { status: "PROPOSED", activeProposalId: offer.id }, { patch: true }),
    ];
}

// Prepara los cambios de stock y el recibo para una reposición de prueba.
function adjustment(product, id, stock, quantity) {
    return [
        write(`products/${product.id}`, { stock: stock + quantity, lastStockAdjustmentId: id }, { patch: true }),
        write(`products/${product.id}/stockAdjustments/${id}`, { ownerId: producer, quantity },
            { create: true, server: ["createdAt"] }),
    ];
}

// Reintenta la reposición sin duplicar el incremento de stock.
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

// Comprueba la aceptación de propuestas ante fallos, reintentos y compras concurrentes.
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
    // Lee el stock disponible y las unidades reservadas del producto de prueba.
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
    const linked = { ...open.offerDocument, id: newIntent() };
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

// Comprueba que la propuesta y el pedido conserven sus precios históricos.
async function historicalPrices() {
    const expiry = new Date("2099-01-01T05:00:00Z");
    const until = "2098-12-31";
    await proposalFixture(expiry, until, 403, { original: null });
    await proposalFixture(expiry, until, 403, { catalogPrice: 5000, original: 9500 });
    const { base, quote, offer } = await proposalFixture(expiry, until, 200,
        { catalogPrice: 5000, price: 4500, quantity: 1 });
    const productPath = `products/${base.product.id}`;
    const offerPath = `proposals/${offer}`;
    // Actualiza el precio del catálogo dentro del escenario de prueba.
    const changeCatalogPrice = (priceCents) => expect(commit(producer, [
        write(productPath, { priceCents }, { patch: true, server: ["updatedAt"] }),
    ]), 200);
    await changeCatalogPrice(9500);
    // Comprueba los importes guardados en la propuesta o en el pedido de prueba.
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
    await expect(commit(producer, confirmSales(oldOrder)), 200);

    const direct = await fixture(3);
    await expect(commit(buyer, purchase(direct, { original: direct.product.priceCents }).writes), 403);
    await expect(commit(buyer, purchase(direct).writes), 200);
    console.log("Historical prices: verified issuance, immutable snapshots and legacy acceptance.");
}

// Comprueba que la cantidad solicitada se limite al stock actual del producto.
async function quoteQuantityRegressions() {
    const expiry = new Date("2099-01-01T05:00:00Z");
    const validUntil = "2098-12-31";
    const stockTwo = await fixture(2, buyer, 2);
    const quoteId = newIntent();
    const quotePath = `quoteRequests/${quoteId}`;
    // Prepara los campos de una solicitud con la cantidad del escenario de prueba.
    const quoteDocument = quantity => ({ id: quoteId, buyerId: buyer, producerId: producer,
        productId: stockTwo.product.id, quantity, details: "", status: "PENDING", activeProposalId: null,
        createdAt: Date.now(), updatedAt: Date.now() });
    await expect(commit(buyer, [write(quotePath, quoteDocument(3), { create: true })]), 403);
    await expect(commit(buyer, [write(quotePath, quoteDocument(2), { create: true })]), 200);
    const legacyQuote = randomUUID();
    const legacyAt = Date.now();
    await expect(commit("owner", [write(`quoteRequests/${legacyQuote}`, { ...quoteDocument(3),
        id: legacyQuote, createdAt: legacyAt, updatedAt: legacyAt }, { create: true })]), 200);
    const excessiveOfferId = newIntent();
    const excessiveOffer = { id: excessiveOfferId, requestId: legacyQuote, buyerId: buyer, producerId: producer,
        status: "PENDING", validUntil: "2098-12-31", expiresAt: new Date("2099-01-01T05:00:00Z"),
        unitPriceCents: 2400, originalUnitPriceCents: 2550, totalCents: 7200, estimatedDays: 2,
        details: "", createdAt: legacyAt, updatedAt: legacyAt };
    await expect(commit(producer, proposalWrites(legacyQuote, excessiveOffer)), 403);
    const proposalId = newIntent();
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
    // Simula una reserva válida realizada desde otra compra.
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

// Construye una compra que agrupa varias líneas del mismo productor.
function groupedPurchase(fixtures) {
    const sorted = [...fixtures].sort((x, y) => x.cart.id.localeCompare(y.cart.id));
    const lines = sorted.map(({ product, cart }) => ({
        productId: product.id, productName: product.name, quantity: cart.quantity,
        unitPriceCents: product.priceCents, cartId: cart.id,
    }));
    const order = purchase(sorted[0], { overrides: {
        sourceId: lines.map(line => line.cartId).join("_"), items: lines,
        totalCents: lines.reduce((sum, line) => sum + line.quantity * line.unitPriceCents, 0),
    } });
    for (const { product, cart } of sorted.slice(1)) {
        order.writes.push(
            write("products/" + product.id, { stock: product.stock - cart.quantity,
                reservedStock: cart.quantity, stockOrderId: order.id }, { patch: true }),
            { delete: name("users/" + buyer + "/cartItems/" + cart.id) },
        );
    }
    for (const { cart } of sorted) {
        order.writes.push(write("users/" + buyer + "/orderOperations/CART_" + cart.id,
            { orderId: order.id }, { create: true }));
    }
    return order;
}

// Comprueba pedidos agrupados, reservas, ventas y permisos usando el emulador.
async function groupedOrderRegressions() {
    const a = await fixture(3, buyer, 1);
    const b = await fixture(10, buyer, 1);
    a.product.priceCents = 8000;
    b.product.priceCents = 9000;
    await expect(commit("owner", [a, b].map(({ product }) =>
        write("products/" + product.id, { priceCents: product.priceCents }, { patch: true }))), 200);
    const order = groupedPurchase([a, b]);
    assert.equal(order.order.totalCents, 17000);
    // Obtiene la ruta del documento que se va a consultar.
    const path = entry => "products/" + entry.product.id;
    // Lee el stock disponible y las unidades reservadas del producto de prueba.
    const inventory = async entry => {
        const data = (await read(buyer, path(entry))).fields;
        return [Number(data.stock.integerValue), Number(data.reservedStock?.integerValue ?? 0)];
    };
    // Localiza la escritura de inventario que corresponde al producto de prueba.
    const productWrite = entry => order.writes.find(operation => operation.update?.name === name(path(entry)));
    await expect(commit("owner", [write(path(b), { stock: 0 }, { patch: true })]), 200);
    await expect(commit(buyer, order.writes), 403);
    assert.deepEqual(await inventory(a), [3, 0]);
    assert.deepEqual(await inventory(b), [0, 0]);
    await expect(commit("owner", [write(path(b), { stock: 10, ownerId: "different-producer" }, { patch: true })]), 200);
    await expect(commit(buyer, order.writes), 403);
    await expect(commit("owner", [write(path(b), { ownerId: producer }, { patch: true })]), 200);
    await expect(commit(buyer, order.writes.filter(operation => operation !== productWrite(b))), 403);
    const badPrice = { ...order.order, totalCents: 16999 };
    await expect(commit(buyer, [write(order.orderPath, badPrice, { create: true, server: ["createdAt", "updatedAt"] }),
        ...order.writes.slice(1)]), 403);
    const forgedPrice = {
        ...order.order,
        items: order.order.items.map((item, index) => index === 0 ? { ...item, unitPriceCents: item.unitPriceCents - 1 } : item),
        totalCents: 16999,
    };
    await expect(commit(buyer, [write(order.orderPath, forgedPrice, { create: true, server: ["createdAt", "updatedAt"] }),
        ...order.writes.slice(1)]), 403);
    const third = await fixture(3, buyer, 1);
    const fourth = await fixture(3, buyer, 1);
    await expect(commit(buyer, groupedPurchase([a, b, third, fourth]).writes), 403);
    assert.deepEqual(await inventory(third), [3, 0]);
    const three = [await fixture(3), await fixture(3), await fixture(3)];
    const maximum = groupedPurchase(three);
    const receiptPath = "users/" + buyer + "/orderOperations/CART_" + maximum.order.items[1].cartId;
    await expect(commit(buyer, maximum.writes.filter(operation => operation.update?.name !== name(receiptPath))), 403);
    await expect(commit(buyer, maximum.writes.filter(operation =>
        operation.delete !== name("users/" + buyer + "/cartItems/" + maximum.order.items[2].cartId))), 403);
    const middle = three.find(entry => entry.product.id === maximum.order.items[1].productId);
    await expect(commit("owner", [write(path(middle), { stock: 1 }, { patch: true })]), 200);
    await expect(commit(buyer, maximum.writes), 403);
    for (const entry of three) assert.deepEqual(await inventory(entry), [entry === middle ? 1 : 3, 0]);
    await expect(commit("owner", [write(path(middle), { stock: 3 }, { patch: true })]), 200);
    await expect(commit(buyer, maximum.writes), 200);
    assert.equal((await read(buyer, receiptPath)).fields.orderId.stringValue, maximum.id);
    await expect(commit(buyer, [write("users/" + buyer + "/cartItems/" + middle.cart.id, middle.cart, { create: true })]), 403);
    const restoreMaximum = three.map(({ product }) => write("products/" + product.id,
        { stock: 3, reservedStock: 0, stockOrderId: maximum.id }, { patch: true }));
    await expect(commit(buyer, [...transition(maximum, "PENDING", "CANCELED", buyer), ...restoreMaximum.slice(0, 2)]), 403);
    await expect(commit(buyer, [...transition(maximum, "PENDING", "CANCELED", buyer), ...restoreMaximum]), 200);
    for (const entry of three) assert.deepEqual(await inventory(entry), [3, 0]);
    await expect(commit(buyer, order.writes), 200);
    await expect(commit(buyer, order.writes.map(({ currentDocument, ...operation }) => operation)), 403);
    assert.equal((await read(buyer, order.claim)).fields.orderId.stringValue, order.id);
    assert.deepEqual(await inventory(a), [2, 1]);
    assert.deepEqual(await inventory(b), [9, 1]);
    const release = [a, b].map(({ product }) => write("products/" + product.id,
        { stock: product.stock, reservedStock: 0, stockOrderId: order.id }, { patch: true }));
    await expect(commit(buyer, transition(order, "PENDING", "CANCELED", buyer, release[0])), 403);
    await expect(commit(buyer, [...transition(order, "PENDING", "CANCELED", buyer), ...release]), 200);
    assert.deepEqual(await inventory(a), [3, 0]);
    assert.deepEqual(await inventory(b), [10, 0]);

    const current = [await fixture(3), await fixture(4), await fixture(5)];
    const production = groupedPurchase(current);
    await expect(commit(buyer, production.writes), 200);
    const confirmed = confirmSales(production);
    await expect(commit(producer, confirmed.slice(0, -1)), 403);
    await expect(commit(producer, confirmed), 200);
    await expect(commit(producer, confirmed), 403);
    for (const { product, cart } of current) {
        assert.equal((await read("viewer", "products/" + product.id)).fields.soldUnits.integerValue,
            String(cart.quantity));
    }
    const consume = current.map(({product, cart}) => write("products/" + product.id,
        { stock: product.stock - cart.quantity, reservedStock: 0, stockOrderId: production.id }, { patch: true }));
    await expect(commit(producer, [...transition(production, "CONFIRMED", "IN_PRODUCTION", producer), ...consume]), 200);
    assert.deepEqual(await inventory(current[0]), [1, 0]);
    assert.deepEqual(await inventory(current[1]), [2, 0]);
    assert.deepEqual(await inventory(current[2]), [3, 0]);

    await expect(commit("owner", [write("users/" + buyer, {
        uid: buyer, names: "Sunmy Isabel", surnames: "Torres", email: buyer + "@example.test", phone: "999999999",
    }, { patch: true, server: ["updatedAt"] })]), 200);
    // Prepara una opinión de prueba con la puntuación y el destinatario indicados.
    const review = (lineIndex, stars = 5, authorName = "Sunmy T.") =>
        ({ lineIndex, authorName, stars, comment: "Opinión ficticia del emulador" });
    // Prepara la publicación de una opinión con la fecha del servidor.
    const reviewWrite = (path, fields) => write(path, fields, { server: ["createdAt"] });
    const producerReviewPath = "publicProducers/" + producer + "/reviews/" + production.id;
    const producerReview = reviewWrite(producerReviewPath, review(-1));
    await expect(commit(buyer, [producerReview]), 403);
    await expect(commit(buyer, [reviewWrite("publicProducers/" + producer + "/reviews/" + order.id, review(-1))]), 403);
    await expect(commit(producer, transition(production, "IN_PRODUCTION", "SHIPPED", producer)), 200);
    await expect(commit(buyer, transition(production, "SHIPPED", "DELIVERED", buyer)), 200);
    const productReviews = production.order.items.map((line, index) => ({
        path: "products/" + line.productId + "/reviews/" + production.id, index,
    }));
    await expect(commit(producer, [producerReview]), 403);
    await expect(commit("outsider", [producerReview]), 403);
    await expect(commit(buyer, [reviewWrite(producerReviewPath, review(-1, 6))]), 403);
    await expect(commit(buyer, [reviewWrite(producerReviewPath, review(-1, 5, "outsider"))]), 403);
    await expect(commit(buyer, [reviewWrite(producerReviewPath, { ...review(-1), authorId: buyer })]), 403);
    await expect(request("viewer", "GET", "/users/" + buyer), 403);
    await expect(commit(buyer, [reviewWrite(productReviews[0].path, review(1))]), 403);
    await expect(commit(buyer, [producerReview, ...productReviews.map(({ path, index }) =>
        reviewWrite(path, review(index, 4)))]), 200);
    await expect(commit(buyer, [producerReview]), 403);
    await expect(commit(producer, [reviewWrite(productReviews[0].path, review(0, 1))]), 403);
    assert.equal((await read("viewer", producerReviewPath)).fields.stars.integerValue, "5");
    assert.equal((await read("viewer", producerReviewPath)).fields.authorName.stringValue, "Sunmy T.");
    assert.equal((await read("viewer", productReviews[1].path)).fields.stars.integerValue, "4");
    const aggregation = await expect(request("viewer", "POST", "/" + path(current[0]) + ":runAggregationQuery", {
        structuredAggregationQuery: {
            structuredQuery: { from: [{ collectionId: "reviews" }] },
            aggregations: [{ alias: "total", count: {} }, { alias: "mean", avg: { field: { fieldPath: "stars" } } }],
        },
    }), 200);
    assert.equal(aggregation[0].result.aggregateFields.total.integerValue, "1");
    assert.equal(aggregation[0].result.aggregateFields.mean.doubleValue, 4);

    const profile = { name: "Productora de prueba", location: "Pisac, Calca, Cusco", productId: a.product.id,
        photo: "https://res.cloudinary.com/tinkuy/image/upload/profile-test.png" };
    const publicPath = "publicProducers/" + producer;
    await expect(request(producer, "GET", "/" + publicPath), 404);
    await expect(commit(producer, [write("users/" + producer, {
        uid: producer, names: profile.name, surnames: "", email: producer + "@example.test",
        phone: "999999999", photoPath: profile.photo,
    }, { create: true, server: ["createdAt", "updatedAt"] })]), 200);
    await expect(commit(buyer, [write(publicPath, profile)]), 403);
    await expect(commit(producer, [write(publicPath, { ...profile, phone: "999999999" })]), 403);
    await expect(commit(producer, [write(publicPath, profile)]), 200);
    const fields = (await read(buyer, publicPath)).fields;
    assert.equal(fields.location.stringValue, profile.location);
    assert.equal(fields.photo.stringValue, profile.photo);
    await expect(request(buyer, "GET", "/users/" + producer), 403);

    // Comprueba qué datos de ubicación son privados y cuáles se pueden consultar.
    {
        const privatePath = "users/" + producer;
        const locationFields = {
            department: "Cusco",
            province: "Calca",
            district: "Pisac"
        };

        await expect(commit(producer, [
            write(privatePath, locationFields, {
                patch: true, server: ["updatedAt"]
            })
        ]), 200);
        const saved = (await read(producer, privatePath)).fields;
        for (const [key, expected] of Object.entries(locationFields)) {
            assert.equal(saved[key].stringValue, expected);
        }

        await expect(commit(buyer, [
            write(privatePath, { district: "Otro" }, {
                patch: true, server: ["updatedAt"]
            })
        ]), 403);
        await expect(commit(producer, [
            write(privatePath, { district: "" }, {
                patch: true, server: ["updatedAt"]
            })
        ]), 403);

        const removal = write(privatePath, { names: profile.name }, {
            patch: true, server: ["updatedAt"]
        });
        removal.updateMask.fieldPaths.push("district");
        await expect(commit(producer, [removal]), 403);

        const publicProfile = { ...profile, ...locationFields };
        await expect(commit(producer, [write(publicPath, publicProfile)]), 200);
        const visible = (await read(buyer, publicPath)).fields;
        for (const [key, expected] of Object.entries(locationFields)) {
            assert.equal(visible[key].stringValue, expected);
        }
        assert.equal(visible.location.stringValue, profile.location);

        await expect(commit(producer, [write(publicPath, profile)]), 403);
        await expect(commit(producer, [
            write(publicPath, { ...publicProfile, location: "" })
        ]), 403);
        assert.equal("phone" in visible, false);
        assert.equal("email" in visible, false);
        await expect(request(buyer, "GET", "/" + privatePath), 403);

        // Guarda la ubicación que usarán los casos siguientes del mismo perfil.
        Object.assign(profile, locationFields);
        console.log("Ubicaciones: persistencia, lectura, privacidad y proteccion aprobadas.");
    }


    const retired = await fixture(3);
    const retiredProduct = path(retired);
    await expect(commit("owner", [write(retiredProduct, {
        retired: true, isActive: false, name: "Demo retirada del emulador",
    }, { patch: true, server: ["updatedAt"] })]), 200);
    await expect(commit(producer, [write(retiredProduct, { isActive: true },
        { patch: true, server: ["updatedAt"] })]), 403);
    await expect(commit(producer, [write(publicPath, { ...profile, productId: retired.product.id })]), 403);
    assert.equal((await read(buyer, retiredProduct)).fields.isActive.booleanValue, false);
    const producerCart = await Promise.all(Array.from({ length: 10 }, () =>
        fixture(4, buyer, 2, "producer-" + randomUUID())));
    const producerOrders = producerCart.map(entry => purchase(entry));
    for (const operation of producerOrders) await expect(commit(buyer, operation.writes), 200);
    assert.equal(new Set(producerOrders.map(operation => operation.order.producerId)).size, 10);
    for (const entry of producerCart) assert.deepEqual(await inventory(entry), [2, 2]);
    console.log("Firestore: máximo de tres líneas, diez productores, reservas, recibos y opiniones.");
}

// Comprueba que las operaciones antiguas no se puedan volver a enviar sin sus recibos.
async function rejectLegacyReplayWithoutReceipts() {
    const base = await fixture(3);
    const cart = { ...base.cart, id: randomUUID() };
    const cartPath = "users/" + buyer + "/cartItems/" + cart.id;
    await expect(commit(buyer, [write(cartPath, cart, { create: true })]), 403);
    await expect(commit("owner", [write(cartPath, cart, { create: true })]), 200);
    await expect(commit(buyer, [write(cartPath, { quantity: 1 }, { patch: true })]), 403);
    const abandoned = purchase({ product: base.product, cart });
    await expect(commit(buyer, abandoned.writes), 403);
    await expect(request("owner", "GET", "/" + abandoned.claim), 404);
    const timestamp = Date.now();
    const quoteId = newIntent();
    const data = { id: quoteId, buyerId: buyer, producerId: producer, productId: base.product.id,
        quantity: 1, details: "", status: "PENDING", activeProposalId: null, createdAt: timestamp, updatedAt: timestamp };
    const oldQuoteId = randomUUID();
    await expect(commit(buyer, [write("quoteRequests/" + oldQuoteId, { ...data, id: oldQuoteId })]), 403);
    await expect(commit(buyer, [write("quoteRequests/" + quoteId, data)]), 200);
    const offerId = newIntent();
    const offer = { id: offerId, requestId: quoteId, buyerId: buyer, producerId: producer,
        status: "PENDING", validUntil: "2098-12-31", expiresAt: new Date("2099-01-01T05:00:00Z"),
        unitPriceCents: 2400, originalUnitPriceCents: 2550, totalCents: 2400, estimatedDays: 2,
        details: "", createdAt: timestamp, updatedAt: timestamp };
    const oldOfferId = randomUUID();
    await expect(commit(producer, proposalWrites(quoteId, { ...offer, id: oldOfferId })), 403);
    await expect(commit(producer, proposalWrites(quoteId, offer)), 200);
    console.log("Barrera comercial: rechazados carrito, cotización, propuesta y pedido anteriores sin depender de recibos.");
}

// Ejecuta los casos comerciales en Firestore Emulator y permite seleccionar las comprobaciones más específicas.
async function main() {
    await rejectLegacyReplayWithoutReceipts();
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

    await groupedOrderRegressions();
    if (process.argv.includes("--quantity-only")) return quoteQuantityRegressions();
    if (process.argv.includes("--acceptance-only")) {
        await acceptanceRegressions();
        return historicalPrices();
    }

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

    const cartId = newIntent();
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
    await expect(commit(producer, confirmSales(order)), 200);
    assert.equal((await read(buyer, `products/${base.product.id}`)).fields.stock.integerValue, "1");
    const restock = write(`products/${base.product.id}`, { stock: 3, stockOrderId: order.id, reservedStock: 0, soldUnits: 0 }, { patch: true });
    await expect(commit(buyer, transition(order, "CONFIRMED", "CANCELED", buyer, restock)), 200);
    await expect(commit(buyer, [restock]), 403);
    await expect(commit(buyer, transition(order, "CONFIRMED", "CANCELED", buyer, restock)), 403);
    assert.equal((await read(buyer, `products/${base.product.id}`)).fields.stock.integerValue, "3");
    assert.equal((await read("viewer", `products/${base.product.id}`)).fields.soldUnits.integerValue, "0");

    const limited = await fixture(2);
    const secondCart = { ...limited.cart, id: newIntent(), userId: "second-buyer" };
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
    const invalidExpiryId = newIntent();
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
    const replacement = { ...retry.offerDocument, id: newIntent(), details: "Tejido a medida" };
    await expect(commit(producer, proposalWrites(retry.quote, replacement)), 403);
    await expect(commit(buyer, [write(`proposals/${retry.offer}`, { status: "REJECTED" }, { patch: true })]), 200);
    await expect(commit(producer, proposalWrites(retry.quote, { ...replacement, details: "a".repeat(1001) })), 403);
    // Conserva el mismo UUID para reintentar la operación después del corte simulado.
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
        commit(producer, proposalWrites(retry.quote, { ...replacement, id: newIntent() })),
    ]);
    assert.equal(competing.filter(result => result.status === 200).length, 1);
    const linked = (await read(buyer, `quoteRequests/${retry.quote}`)).fields.activeProposalId.stringValue;
    assert.equal((await read(buyer, `proposals/${linked}`)).fields.details.stringValue, replacement.details);
    await expect(commit(producer, proposalWrites(retry.quote, { ...replacement, id: linked })), 403);
    await expect(commit(buyer, purchase(retry.base, { offer: retry.offer, quote: retry.quote, price: 2400 }).writes), 403);
    const lifecycle = purchase(retry.base, { offer: linked, quote: retry.quote, price: 2400 });
    await expect(commit(buyer, lifecycle.writes), 200);
    const lifecycleStock = `products/${retry.base.product.id}`;
    // Lee el stock disponible y las unidades reservadas del producto de prueba.
    const stockState = async () => {
        const item = (await read(producer, lifecycleStock)).fields;
        return [Number(item.stock.integerValue), Number(item.reservedStock.integerValue)];
    };
    assert.deepEqual(await stockState(), [1, 2]);
    assert.equal((await read(buyer, lifecycle.claim)).fields.orderId.stringValue, lifecycle.id);
    await expect(commit(buyer, purchase(retry.base, { offer: linked, quote: retry.quote, price: 2400 }).writes), 403);
    await expect(commit(buyer, transition(lifecycle, "PENDING", "CONFIRMED", buyer)), 403);
    await expect(commit(producer, confirmSales(lifecycle)), 200);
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
    await expect(commit(producer, proposalWrites(retry.quote, { ...replacement, id: newIntent() })), 403);
    await expect(commit(producer, proposalWrites(old.quote, {
        ...replacement, id: newIntent(), requestId: old.quote,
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
        ...replacement, id: newIntent(), requestId: unreviewed,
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
    // Intenta cancelar la compra mientras controla la versión del inventario.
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
    await expect(commit(producer, confirmSales(cappedOrder)), 200);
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
    // Consulta la colección del emulador aplicando el filtro solicitado.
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
