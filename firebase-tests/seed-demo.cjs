const { parseArgs } = require('node:util')
const { client } = require('./regularize.cjs')
const categories = require('./fixtures/categories.json').categories

const project = 'demo-tinkuy-integration'
// Representa un texto con el tipo requerido por Firestore.
const str = stringValue => ({ stringValue })
// Representa un entero con el tipo requerido por Firestore.
const int = value => ({ integerValue: String(value) })
// Representa un booleano con el tipo requerido por Firestore.
const bool = booleanValue => ({ booleanValue })
// Construye una lista de objetos en el formato tipado de Firestore.
const maps = (...rows) => ({ arrayValue: { values: rows.map(fields => ({ mapValue: { fields } })) } })

// Prepara las categorías y, si se indican cuentas de prueba, los escenarios comerciales del emulador.
async function main() {
  const { values: { buyer, producer } } = parseArgs({
    options: { buyer: { type: 'string' }, producer: { type: 'string' } }
  })
  if (Boolean(buyer) !== Boolean(producer) || (buyer && buyer === producer)) {
    throw new Error('Indica dos correos de prueba distintos con --buyer y --producer, o ninguno.')
  }
  const db = client(project, true, true)
  const pending = []
  // Agrega a la siembra del emulador solo los documentos que todavía no existen.
  async function add(collection, rows) {
    const found = new Set((await db.docs(collection)).map(doc => doc.name))
    for (const [key, fields] of Object.entries(rows)) {
      const name = `${db.path}/${collection}/${key}`
      if (!found.has(name)) pending.push({ update: { name, fields }, currentDocument: { exists: false } })
    }
  }
  await add('categories', Object.fromEntries(Object.values(categories).map(row => [row.id, {
    id: str(row.id), name: str(row.name), description: str(row.description),
    isActive: bool(row.isActive), updatedAt: int(row.updatedAt)
  }])))
  if (buyer) {
    const accounts = await db.accounts()
    // Busca el UID de una cuenta verificada con el correo indicado en el emulador.
    const uid = email => accounts.find(account => account.email === email && account.emailVerified && !account.disabled)?.localId
    const buyerId = uid(buyer)
    const producerId = uid(producer)
    if (!buyerId || !producerId) throw new Error('Registra y verifica ambas cuentas en Auth Emulator antes de cargar los casos.')
    const now = Date.now()
    const timestamp = { timestampValue: new Date(now).toISOString() }
    const valid = { id: str('demo-catalogo-regularizado'), ownerId: str(producerId), categoryId: str('textiles'),
      name: str('Tejido demo regularizado'), description: str('Muestra de prueba'), stock: int(10), unit: str('unidad'),
      priceCents: int(2500), isActive: bool(true), catalogVersion: int(1), updatedAt: timestamp }
    const { catalogVersion, stock, unit, updatedAt, ...withoutStock } = valid
    await add('products', {
      'demo-catalogo-regularizado': valid,
      'demo-sin-stock': { ...withoutStock, id: str('demo-sin-stock'), name: str('Demo sin stock registrado') },
      'demo-sin-categoria': { ...withoutStock, id: str('demo-sin-categoria'), name: str('Demo sin categoría válida'),
        categoryId: str('NONE'), stock, unit, updatedAt }
    })
    const history = '751326d3-0dea-48dd-9bc7-8c0243e72199'
    await add('orders', { [history]: { id: str(history), buyerId: str(buyerId), producerId: str(producerId),
      sourceType: str('CART'), sourceId: str('demo-carrito-historico'), status: str('PENDING'),
      updatedAt: int(now), createdDate: str('2026-12-06'), shippingCents: int(0), totalCents: int(2500),
      items: maps({ productId: valid.id, name: valid.name, quantity: int(1), unitPriceCents: int(2500) }),
      events: maps({ id: str('demo-evento-inicial'), actorId: str(buyerId), from: { nullValue: null },
        to: str('PENDING'), createdAt: int(now) }) } })
    await add('proposals', { 'demo-propuesta-huerfana': { id: str('demo-propuesta-huerfana'), requestId: str('demo-solicitud-ausente'),
      buyerId: str(buyerId), producerId: str(producerId), unitPriceCents: int(2500), totalCents: { doubleValue: 2500 },
      estimatedDays: int(2), validUntil: str('2099-01-01'), status: str('PENDING'), createdAt: int(now), updatedAt: int(now) } })
  }
  if (pending.length) await db.commit(pending)
  console.log(`${project}: ${pending.length} documentos demo creados. Se conservaron los existentes.`)
}

main().catch(error => {
  console.error(error.message)
  process.exitCode = 1
})
