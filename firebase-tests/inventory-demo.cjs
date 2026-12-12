const { client } = require('./regularize.cjs')

const legacyRoomIds = new Set(['Alpaca', 'Ceramic', 'Sheep', 'Retablo', 'Coffee'])
const emulatorProductIds = new Set(['demo-catalogo-regularizado', 'demo-sin-stock', 'demo-sin-categoria'])
const emulatorOrderId = '751326d3-0dea-48dd-9bc7-8c0243e72199'
const emulatorProposalId = 'demo-propuesta-huerfana'
// Extrae el identificador final de un documento de Firestore.
const id = doc => doc.name.split('/').at(-1)
// Obtiene la ruta del documento que se va a consultar.
const path = doc => doc.name.split('/documents/')[1]
// Lee un campo tipado del documento que se está inventariando.
const value = (doc, key) => doc.fields?.[key]
// Representa un texto con el tipo requerido por Firestore.
const str = (doc, key) => value(doc, key)?.stringValue ?? null
// Representa un entero con el tipo requerido por Firestore.
const int = (doc, key) => value(doc, key)?.integerValue ?? null
// Obtiene las líneas guardadas en el documento del pedido.
const items = doc => value(doc, 'items')?.arrayValue?.values ?? []
// Comprueba si el pedido contiene el identificador de producto buscado.
const identifies = (doc, productId) => items(doc).some(row => row.mapValue?.fields?.productId?.stringValue === productId)
// Prepara la referencia y los datos de vínculo que se muestran en el informe.
const link = doc => ({
  path: path(doc), buyerId: str(doc, 'buyerId'), producerId: str(doc, 'producerId'), status: str(doc, 'status')
})

// Genera un inventario de solo lectura de datos de demostración y sus referencias comerciales.
async function main() {
  const flags = process.argv.slice(2)
  if (flags.length !== 0 && (flags.length !== 1 || flags[0] !== '--emulator')) {
    throw new Error('Uso: node firebase-tests/inventory-demo.cjs [--emulator]')
  }
  const emulator = flags.length === 1
  const project = emulator ? 'demo-tinkuy-integration' : 'tinkuy-cb3e2'
  const db = client(project, emulator, false)
  const [products, requests, proposals, orders] = await Promise.all(
    ['products', 'quoteRequests', 'proposals', 'orders'].map(db.docs))
  const candidates = products.filter(doc => legacyRoomIds.has(id(doc)) || emulatorProductIds.has(id(doc)) ||
    /\b(demo|de muestra)\b/i.test([str(doc, 'name'), str(doc, 'description')].filter(Boolean).join(' ')))
  const cartItems = candidates.length ? await db.cartItems() : []
  const report = []
  for (const product of candidates) {
    const productId = id(product)
    const requestLinks = requests.filter(doc => str(doc, 'productId') === productId)
    const requestIds = new Set(requestLinks.map(id))
    const proposalLinks = proposals.filter(doc => requestIds.has(str(doc, 'requestId')) || str(doc, 'productId') === productId)
    const proposalIds = new Set(proposalLinks.map(id))
    const orderLinks = orders.filter(doc => identifies(doc, productId) ||
      (str(doc, 'sourceType') === 'PROPOSAL' && proposalIds.has(str(doc, 'sourceId'))) ||
      id(doc) === str(product, 'stockOrderId'))
    const [adjustments, reviews] = await Promise.all([
      db.docs(`products/${productId}/stockAdjustments`), db.docs(`products/${productId}/reviews`)
    ])
    report.push({
      path: path(product), name: str(product, 'name'), ownerId: str(product, 'ownerId'), updateTime: product.updateTime,
      evidence: legacyRoomIds.has(productId) ? 'ID del sembrador histórico de Room' :
        emulatorProductIds.has(productId) ? 'ID del fixture del emulador' : 'Etiqueta demo en el catálogo',
      inventory: { stock: int(product, 'stock'), reservedStock: int(product, 'reservedStock'),
        stockOrderId: str(product, 'stockOrderId'), adjustments: adjustments.map(path) },
      requests: requestLinks.map(link), proposals: proposalLinks.map(link), orders: orderLinks.map(link),
      cartItems: cartItems.filter(doc => str(doc, 'productId') === productId).map(path), reviews: reviews.map(path)
    })
  }
  console.log(JSON.stringify({
    project,
    candidatesForReview: report,
    independentFixtureOrders: orders.filter(doc => id(doc) === emulatorOrderId ||
      str(doc, 'sourceId')?.startsWith('sample-proposal:')).map(link),
    independentFixtureProposals: proposals.filter(doc => id(doc) === emulatorProposalId ||
      id(doc).startsWith('sample-')).map(link)
  }, null, 2))
}

main().catch(error => {
  console.error(error.message)
  process.exitCode = 1
})
