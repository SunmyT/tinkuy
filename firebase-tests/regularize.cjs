const { execSync } = require('node:child_process')
const { createHash } = require('node:crypto')
const { openSync, closeSync, existsSync, fsyncSync, readFileSync, realpathSync, writeFileSync } = require('node:fs')
const { dirname, relative, resolve } = require('node:path')
const { isDeepStrictEqual, parseArgs } = require('node:util')
const seed = require('./fixtures/categories.json').categories

const production = 'tinkuy-cb3e2'
const demo = 'demo-tinkuy-integration'
// Representa un texto con el tipo requerido por Firestore.
const string = stringValue => ({ stringValue })
// Representa un entero con el tipo requerido por Firestore.
const integer = value => ({ integerValue: String(value) })
const uuid = /^[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}$/i
// Extrae el identificador final de un documento de Firestore.
const id = doc => doc.name.split('/').at(-1)
// Obtiene un campo del documento cuando está presente.
const field = (doc, key) => doc?.fields?.[key]
// Representa un texto con el tipo requerido por Firestore.
const str = (doc, key) => field(doc, key)?.stringValue
// Comprueba que el valor de texto no exceda el límite de longitud.
const bounded = (value, max) => typeof value === 'string' && [...value].length <= max
// Comprueba que el campo represente un entero del rango permitido.
const intIn = (value, min, max) => /^-?\d+$/.test(value?.integerValue ?? '') &&
  Number(value.integerValue) >= min && Number(value.integerValue) <= max
// Valida una fecha de Firestore o una fecha numérica histórica.
const validTime = value => Number.isFinite(Date.parse(value?.timestampValue)) ||
  [[946684800, 4102444800], [946684800000, 4102444800000],
    [946684800000000, 4102444800000000]].some(([min, max]) => intIn(value, min, max))

// Prepara el cliente de lectura o escritura con los controles del entorno indicado.
function client(project, emulator, writing) {
  if (emulator ? project !== demo : project !== production) throw new Error('Proyecto incorrecto')
  const host = process.env.FIRESTORE_EMULATOR_HOST
  if (emulator && !/^127\.0\.0\.1:\d{1,5}$/.test(host ?? '')) throw new Error('Emulador debe estar en loopback')
  if (!emulator && host) throw new Error('Desactiva FIRESTORE_EMULATOR_HOST para acceder a producción')
  const target = emulator ? `http://${host}` : 'https://firestore.googleapis.com'
  const headers = { 'Content-Type': 'application/json' }
  if (emulator) headers.Authorization = 'Bearer owner'
  else {
    const token = execSync('gcloud auth print-access-token', { encoding: 'utf8', stdio: ['ignore', 'pipe', 'ignore'] }).trim()
    if (!token) throw new Error('gcloud no devolvió autenticación')
    headers.Authorization = `Bearer ${token}`
    headers['x-goog-user-project'] = project
  }
  const path = `projects/${project}/databases/(default)/documents`
  // Envía la petición a la API configurada y devuelve su respuesta.
  async function request(url, body) {
    const response = await fetch(url, { headers, redirect: 'error', signal: AbortSignal.timeout(30000),
      ...(body ? { method: 'POST', body: JSON.stringify(body) } : {}) })
    if (!response.ok) throw new Error(`API HTTP ${response.status} (${url.includes('identitytoolkit') ? 'Auth' : 'Firestore'})`)
    return response.json()
  }
  // Recorre las páginas de la colección o consulta para recuperar todos los resultados.
  async function pages(url, list, size) {
    const rows = []
    let pageToken
    do {
      const query = new URLSearchParams(size)
      if (pageToken) query.set('pageToken', pageToken)
      const page = await request(`${url}?${query}`)
      rows.push(...(page[list] ?? []))
      pageToken = page.nextPageToken
    } while (pageToken)
    return rows
  }
  return {
    path,
    // Lista los documentos de la colección indicada.
    docs: collection => pages(`${target}/v1/${path}/${collection}`, 'documents', { pageSize: '100' }),
    // Recupera las líneas de carritos mediante una consulta de grupo de colecciones.
    cartItems: async () => {
      const result = await request(`${target}/v1/${path}:runQuery`, { structuredQuery: {
        from: [{ collectionId: 'cartItems', allDescendants: true }],
        select: { fields: [{ fieldPath: 'productId' }] }
      } })
      return result.flatMap(row => row.document ? [row.document] : [])
    },
    // Lista las cuentas del entorno que se está revisando.
    accounts: () => pages(emulator
      ? `http://127.0.0.1:${authPort()}/identitytoolkit.googleapis.com/v1/projects/${project}/accounts:batchGet`
      : `https://identitytoolkit.googleapis.com/v1/projects/${project}/accounts:batchGet`, 'users', { maxResults: '100' }),
    // Envía al servidor las escrituras que deben aplicarse juntas.
    commit: writes => {
      if (!writing) throw new Error('Este modo no admite escrituras')
      return request(`${target}/v1/${path}:commit`, { writes })
    }
  }
}

// Comprueba que el puerto configurado para Authentication corresponda al emulador local.
function authPort() {
  const host = process.env.FIREBASE_AUTH_EMULATOR_HOST
  if (!/^127\.0\.0\.1:\d{1,5}$/.test(host ?? '')) throw new Error('Auth Emulator debe estar en loopback')
  return host.split(':')[1]
}

// Revisa los documentos y calcula qué cambios se pueden proponer sin alterar el inventario.
async function inspect(db, timestamp) {
  const [categories, users, products, requests, proposals, orders, accounts] = await Promise.all([
    ...['categories', 'users', 'products', 'quoteRequests', 'proposals', 'orders'].map(db.docs), db.accounts()
  ])
  const auth = new Set(accounts.filter(account => !account.disabled).map(account => account.localId))
  const catalog = new Map(categories.map(doc => [id(doc), doc]))
  const listed = new Map(products.map(doc => [id(doc), doc]))
  const plan = []
  const report = []
  const epoch = integer(Date.parse(timestamp))
  const stamp = { timestampValue: timestamp }
  // Agrega al informe solo los campos cuyo valor realmente cambiaría.
  function change(alias, doc, patch) {
    const changes = Object.fromEntries(Object.entries(patch).filter(([key, value]) => !isDeepStrictEqual(field(doc, key), value)))
    if (!Object.keys(changes).length) return
    plan.push({ doc, changes, alias })
    report.push({ alias, before: Object.fromEntries(Object.keys(changes).map(key => [key, field(doc, key) ?? null])), after: changes })
  }
  for (const doc of categories) {
    const key = id(doc)
    if (Object.hasOwn(seed, key) && str(doc, 'id') === key && str(doc, 'name') === seed[key].name &&
        field(doc, 'updatedAt')?.integerValue === '0') {
      change(`categories/${key}`, doc, { updatedAt: epoch })
    }
  }
  for (const [index, doc] of products.entries()) {
    const alias = `products#${index + 1}`
    const category = str(doc, 'categoryId')
    const canonical = category?.toLowerCase()
    const target = catalog.get(category) ?? (canonical && Object.hasOwn(seed, canonical) ? catalog.get(canonical) : undefined)
    const issues = []
    if (!target || str(target, 'id') !== id(target) || field(target, 'isActive')?.booleanValue !== true ||
        (id(target) !== category && str(target, 'name') !== seed[canonical].name)) issues.push('Categoría sin correspondencia acreditada')
    if (!auth.has(str(doc, 'ownerId'))) issues.push('Propietario sin cuenta habilitada')
    if (str(doc, 'id') !== id(doc)) issues.push('ID interno distinto de la ruta')
    for (const [key, limit] of Object.entries({ name: 120, description: 4000, unit: 64, imagePath: 1024, producer: 120, region: 120 })) {
      if ((['name', 'description', 'unit'].includes(key) || field(doc, key)) &&
          (!bounded(str(doc, key), limit) || (['name', 'unit'].includes(key) && !str(doc, key).trim()))) issues.push(key)
    }
    if (!intIn(field(doc, 'stock'), 0, 2147483647)) issues.push('stock')
    if (!intIn(field(doc, 'priceCents'), 1, 214748364799)) issues.push('priceCents')
    if (!validTime(field(doc, 'updatedAt'))) issues.push('updatedAt')
    if (field(doc, 'isActive')?.booleanValue !== true) issues.push('Producto inactivo o isActive inválido')
    if (['reservedStock', 'stockOrderId', 'lastStockAdjustmentId', 'writeRevision'].some(key => field(doc, key))) {
      issues.push('Marcadores existentes que requieren revisión')
    }
    const version = field(doc, 'catalogVersion')
    if (version && !intIn(version, 0, 1)) issues.push('catalogVersion desconocida')
    if (issues.length) {
      report.push({ alias, review: issues, ...(category === 'NONE' ? { category } : {}) })
    } else if (version?.integerValue !== '1' || category !== id(target)) {
      change(alias, doc, { categoryId: string(id(target)), catalogVersion: integer(1), updatedAt: stamp })
    }
  }
  for (const [index, user] of users.entries()) {
    const uid = id(user)
    const rows = await db.docs(`users/${encodeURIComponent(uid)}/cartItems`)
    const claims = new Set((await db.docs(`users/${encodeURIComponent(uid)}/orderOperations`)).map(id))
    for (const [i, doc] of rows.entries()) {
      if (field(doc, 'updatedAt')?.integerValue !== '0') continue
      const alias = `users#${index + 1}/cartItems#${i + 1}`
      const productId = str(doc, 'productId')
      if (str(user, 'uid') === uid && auth.has(uid) && uuid.test(id(doc)) && str(doc, 'id') === id(doc) &&
          str(doc, 'userId') === uid && bounded(productId, 128) && listed.has(productId) &&
          intIn(field(doc, 'quantity'), 1, 999) && !claims.has(`CART_${id(doc)}`) &&
          !orders.some(order => str(order, 'buyerId') === uid && str(order, 'sourceType') === 'CART' && str(order, 'sourceId') === id(doc)) &&
          Object.keys(doc.fields).length === 5) {
        change(alias, doc, { updatedAt: epoch })
      } else report.push({ alias, review: ['Identidad, producto, cantidad u origen de carrito incongruente'] })
    }
  }
  for (const [index, doc] of requests.entries()) {
    const owner = str(listed.get(str(doc, 'productId')), 'ownerId')
    report.push({ alias: `quoteRequests#${index + 1}`, review: [
      str(doc, 'producerId') === 'unassigned' && owner === str(doc, 'buyerId')
        ? 'El dueño actual del producto es el comprador; asignarlo crearía una autocotización'
        : 'Conciliar participantes y vínculo con el producto antes de reemitir'
    ] })
  }
  for (const [index, doc] of proposals.entries()) {
    report.push({ alias: `proposals#${index + 1}`, review: [
      requests.some(request => id(request) === str(doc, 'requestId')) ? 'Verificar solicitud y vigencia' : 'Solicitud ausente; conservar como histórica'
    ] })
  }
  return { plan, report, counts: { categories: categories.length, users: users.length, products: products.length,
    quoteRequests: requests.length, proposals: proposals.length, orders: orders.length } }
}

// Guarda un registro de los cambios o un respaldo en el archivo solicitado.
function journal(file, object) {
  const handle = openSync(file, 'wx', 0o600)
  try {
    writeFileSync(handle, JSON.stringify(object, null, 2))
    fsyncSync(handle)
  } finally {
    closeSync(handle)
  }
}

// Comprueba que el respaldo se guarde en una ubicación aceptada.
function protectedPath(path) {
  const file = resolve(realpathSync(dirname(resolve(path))), resolve(path).split(/[\\/]/).at(-1))
  const fromRepo = relative(realpathSync(resolve(__dirname, '..')), file)
  if (!/^\.\.(?:[\\/]|$)/.test(fromRepo) && !/^[A-Z]:/i.test(fromRepo)) throw new Error('El respaldo debe quedar fuera del repositorio')
  return file
}

// Construye una escritura con su máscara y precondición cuando corresponden.
function write(doc, fields, mask, updateTime) {
  return { update: { name: doc.name, fields }, updateMask: { fieldPaths: mask }, currentDocument: { updateTime } }
}

// Genera el informe y, si se solicita, aplica o restaura cambios de catálogo con respaldo.
async function main() {
  const { values: opts } = parseArgs({ options: {
    project: { type: 'string' }, emulator: { type: 'boolean' }, mode: { type: 'string', default: 'dry-run' },
    backup: { type: 'string' }, confirm: { type: 'string' }, at: { type: 'string' }, expect: { type: 'string' }
  } })
  const { project, emulator, mode } = opts
  if (!['dry-run', 'apply', 'rollback'].includes(mode)) throw new Error('Modo inválido')
  if (mode !== 'dry-run' && (!opts.backup || opts.confirm !== project)) throw new Error('Se requiere --backup y --confirm con el proyecto exacto')
  const db = client(project, emulator, mode !== 'dry-run')
  const file = mode !== 'dry-run' ? protectedPath(opts.backup) : undefined
  if (mode === 'rollback') {
    const backup = JSON.parse(readFileSync(file, 'utf8'))
    const applied = JSON.parse(readFileSync(`${file}.applied.json`, 'utf8'))
    if (backup.project !== project || backup.emulator !== !!emulator || applied.project !== project ||
        backup.plan.length !== applied.updateTimes.length || !backup.plan.length ||
        backup.plan.some(({ doc }) => !doc.name.startsWith(`${db.path}/`))) throw new Error('Respaldo incompatible')
    if (existsSync(`${file}.rollback.json`)) {
      console.log(JSON.stringify({ project, mode, restored: 0, alreadyRestored: true }))
      return
    }
    const result = await db.commit(backup.plan.map(({ doc, changes }, i) =>
      write(doc, doc.fields, Object.keys(changes), applied.updateTimes[i])))
    journal(`${file}.rollback.json`, { project, commitTime: result.commitTime })
    console.log(JSON.stringify({ project, mode, restored: backup.plan.length }))
    return
  }
  const timestamp = opts.at ?? new Date().toISOString()
  if (!Number.isFinite(Date.parse(timestamp)) || new Date(timestamp).toISOString() !== timestamp ||
      !validTime(integer(Date.parse(timestamp))) || Date.parse(timestamp) > Date.now()) throw new Error('Fecha ISO UTC inválida')
  const { plan, report, counts } = await inspect(db, timestamp)
  const fingerprint = createHash('sha256').update(JSON.stringify([project, !!emulator, timestamp,
    plan.map(({ doc, changes }) => [doc.name, doc.updateTime, changes])])).digest('hex')
  console.log(JSON.stringify({ project, mode, timestamp, fingerprint, counts, automatic: plan.length, report }, null, 2))
  if (mode === 'dry-run' || !plan.length) return
  if (opts.expect !== fingerprint) throw new Error('El plan cambió o falta confirmar el fingerprint del dry-run')
  if (plan.length > 100 || plan.some(({ doc }) => !doc.updateTime)) throw new Error('Lote fuera de los límites de seguridad')
  journal(file, { project, emulator: !!emulator, plan })
  const result = await db.commit(plan.map(({ doc, changes }) => write(doc, changes, Object.keys(changes), doc.updateTime)))
  journal(`${file}.applied.json`, { project, commitTime: result.commitTime, updateTimes: result.writeResults.map(row => row.updateTime) })
}

if (require.main === module) main().catch(error => {
  console.error(error.message)
  process.exitCode = 1
})
module.exports = { client, inspect, write }
