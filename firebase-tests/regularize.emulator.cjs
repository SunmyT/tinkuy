const assert = require('node:assert/strict')
const { execFileSync, spawnSync } = require('node:child_process')
const { mkdtempSync, existsSync, readFileSync } = require('node:fs')
const { tmpdir } = require('node:os')
const { join } = require('node:path')
const { randomUUID } = require('node:crypto')
const { client, write } = require('./regularize.cjs')
const seed = require('./fixtures/categories.json').categories

const project = 'demo-tinkuy-integration'
const db = client(project, true, true)
const authHost = process.env.FIREBASE_AUTH_EMULATOR_HOST
assert.match(authHost ?? '', /^127\.0\.0\.1:\d{1,5}$/)
const firestore = `http://${process.env.FIRESTORE_EMULATOR_HOST}/v1/${db.path}`
// Representa un texto con el tipo requerido por Firestore.
const S = stringValue => ({ stringValue })
// Representa un entero con el tipo requerido por Firestore.
const I = value => ({ integerValue: String(value) })
// Representa un booleano con el tipo requerido por Firestore.
const B = booleanValue => ({ booleanValue })
// Representa un mapa con el tipo requerido por Firestore.
const object = fields => ({ mapValue: { fields } })
// Representa un arreglo con el tipo requerido por Firestore.
const list = values => ({ arrayValue: { values } })
// Prepara un documento del caso de prueba con sus campos tipados.
const doc = (path, fields) => ({ name: `${db.path}/${path}`, fields })
const cli = join(__dirname, 'regularize.cjs')
const args = [cli, '--project', project, '--emulator']
// Construye los argumentos que necesita una aplicación de cambios con respaldo y huella del plan.
const apply = (plan, backup) => ['--mode', 'apply', '--confirm', project, '--backup', backup,
  '--at', plan.timestamp, '--expect', plan.fingerprint]
// Ejecuta el comando de prueba y captura el resultado.
const run = (...options) => JSON.parse(execFileSync(process.execPath, [...args, ...options], { encoding: 'utf8' }))
// Comprueba que una operación inválida se rechace en el caso de prueba.
const reject = (...options) => assert.notEqual(spawnSync(process.execPath, [...args, ...options]).status, 0)

// Crea la cuenta de prueba y devuelve los datos que necesita la simulación.
async function signUp(label) {
  const response = await fetch(`http://${authHost}/identitytoolkit.googleapis.com/v1/accounts:signUp?key=demo`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ email: `${label}@example.invalid`, password: 'fixture-only', returnSecureToken: true })
  })
  assert.equal(response.status, 200)
  return response.json()
}

// Comprueba en el emulador las restricciones, el respaldo y la restauración del proceso de regularización.
async function main() {
  const [buyer, producer, outsider] = await Promise.all(['buyer', 'producer', 'outsider'].map(signUp))
  const profile = `users/${buyer.localId}`
  const categoryDocs = Object.entries(seed).map(([id, row]) => doc(`categories/${id}`, {
    id: S(id), name: S(row.name), description: S(row.description), isActive: B(true), updatedAt: I(0)
  }))
  const product = { ownerId: S(producer.localId), name: S('Producto de prueba'), description: S(''),
    unit: S('unidad'), priceCents: I(2500), stock: I(100), isActive: B(true), updatedAt: I(1796586129218) }
  const products = ['Textiles', 'Ceramics', 'Food', 'Food', 'NONE', 'Textiles'].map((category, index) => {
    const id = `product-${index + 1}`
    const fields = { ...product, id: S(id), categoryId: S(category) }
    if (index === 3) for (const key of ['unit', 'stock', 'updatedAt']) delete fields[key]
    if (index === 4) fields.ownerId = S(buyer.localId)
    return doc(`products/${id}`, fields)
  })
  const carts = ['product-1', 'product-2'].map(productId => {
    const id = randomUUID()
    return doc(`${profile}/cartItems/${id}`, {
      id: S(id), userId: S(buyer.localId), productId: S(productId), quantity: I(1), updatedAt: I(0)
    })
  })
  const historicalLines = [[4, 1, 2500], [1, 1, 8500], [4, 2, 2500], [4, 4, 2500], [3, 5, 2800]]
  const orders = [buyer.localId, 'unassigned', buyer.localId, buyer.localId, 'unassigned'].map((producerId, index) => {
    const id = randomUUID()
    const [productNumber, quantity, price] = historicalLines[index]
    return doc(`orders/${id}`, {
      id: S(id), buyerId: S(buyer.localId), producerId: S(producerId), status: S('PENDING'),
      createdDate: S('2026-12-06'), updatedAt: I(1796586129218),
      sourceType: S('CART'), sourceId: S(`historic-cart-${index}`), shippingCents: I(0), totalCents: I(quantity * price),
      items: list([object({ productId: S(`product-${productNumber}`), name: S('Producto de prueba'),
        quantity: I(quantity), unitPriceCents: I(price) })]),
      events: list([object({ id: S('historic-event'), actorId: S(buyer.localId), from: { nullValue: null },
        to: S('PENDING'), createdAt: I(1796586129218) })])
    })
  })
  await db.commit([...categoryDocs, ...products, ...carts, ...orders,
    doc(profile, { uid: S(buyer.localId), names: S('Perfil de prueba'), surnames: S(''), email: S(buyer.email),
      phone: S(''), updatedAt: I(1796586129218) }),
    doc('quoteRequests/quote-fixture', { buyerId: S(buyer.localId), producerId: S('unassigned'), productId: S('product-5') }),
    doc('proposals/proposal-fixture', { requestId: S('absent'), buyerId: S(buyer.localId), producerId: S('absent'),
      totalCents: { doubleValue: 34000 }, validUntil: S('2026-12-31'), status: S('PENDING') })
  ].map(update => ({ update, currentDocument: { exists: false } })))

  for (const order of orders) {
    const route = `${firestore}/orders/${order.fields.id.stringValue}`
    assert.equal((await fetch(route, { headers: { Authorization: `Bearer ${buyer.idToken}` } })).status, 200)
    assert.equal((await fetch(route, { headers: { Authorization: `Bearer ${outsider.idToken}` } })).status, 403)
    const events = await fetch(`${route}/events`, { headers: { Authorization: `Bearer ${buyer.idToken}` } })
    assert.equal(events.status, 200)
    assert.equal((await events.json()).documents, undefined)
  }

  const plan = run()
  assert.equal(plan.automatic, 9)
  assert.equal(plan.report.filter(row => row.review).length, 4)
  assert.equal((await db.docs('categories'))[0].fields.updatedAt.integerValue, '0')
  const backup = join(mkdtempSync(join(tmpdir(), 'tinkuy-fixtures-')), 'backup.json')
  const [before] = await db.docs('categories')
  await db.commit([write(before, { updatedAt: I(1) }, ['updatedAt'], before.updateTime)])
  reject(...apply(plan, backup))
  assert.equal(existsSync(backup), false)
  await assert.rejects(db.commit([write(before, { updatedAt: I(0) }, ['updatedAt'], before.updateTime)]))
  const [changed] = await db.docs('categories')
  await db.commit([write(changed, { updatedAt: I(0) }, ['updatedAt'], changed.updateTime)])

  const fresh = run()
  assert.equal(run(...apply(fresh, backup)).automatic, 9)
  assert.equal(JSON.parse(readFileSync(backup, 'utf8')).plan.length, 9)
  assert.equal(run().automatic, 0)
  for (const [i, row] of (await db.docs('products')).entries()) {
    const original = products[i].fields
    if (i === 3 || i === 4) assert.deepEqual(row.fields, original)
    else assert.deepEqual(row.fields, { ...original, catalogVersion: I(1),
      categoryId: S(original.categoryId.stringValue.toLowerCase()), updatedAt: { timestampValue: fresh.timestamp } })
  }
  assert.equal((await db.docs('proposals'))[0].fields.expiresAt, undefined)
  assert.equal((await db.docs('quoteRequests'))[0].fields.producerId.stringValue, 'unassigned')
  for (const row of await db.docs('orders')) assert.deepEqual(row.fields, orders.find(order => order.name === row.name).fields)
  for (const cart of await db.docs(`${profile}/cartItems`)) {
    const original = carts.find(row => row.name === cart.name)
    assert.deepEqual(cart.fields, { ...original.fields, updatedAt: I(Date.parse(fresh.timestamp)) })
  }
  const rollback = ['--mode', 'rollback', '--confirm', project, '--backup', backup]
  assert.equal(run(...rollback).restored, 9)
  assert.equal(run(...rollback).restored, 0)
  assert.equal(run().automatic, 9)
  assert.equal((await db.docs('products'))[0].fields.catalogVersion, undefined)
  const nextBackup = `${backup}.concurrent`
  assert.equal(run(...apply(run(), nextBackup)).automatic, 9)
  const [latest] = await db.docs('categories')
  await db.commit([write(latest, { updatedAt: I(99) }, ['updatedAt'], latest.updateTime)])
  reject('--mode', 'rollback', '--confirm', project, '--backup', nextBackup)
  assert.equal((await db.docs('categories'))[0].fields.updatedAt.integerValue, '99')
  assert.equal((await db.docs('products'))[0].fields.catalogVersion.integerValue, '1')
  console.log('OK: Auth por rol, nueve cambios, dry-run, concurrencia, respaldo, idempotencia y reversión atómica.')
}

main().catch(error => {
  console.error(error)
  process.exitCode = 1
})
