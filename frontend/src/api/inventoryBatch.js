export const MAX_INVENTORY_BATCH_SIZE = 100

export function matchesInventoryPreview(operations, preview) {
  return Array.isArray(preview?.operations) && operations.length === preview.operations.length
    && operations.every((operation, index) => operation.requestId === preview.operations[index]?.requestId)
}

export function inventoryExecutionPayload(operations, preview) {
  if (!operations.length || preview?.valid !== true || !matchesInventoryPreview(operations, preview)) {
    return null
  }
  if (!operations.every((operation, index) => {
    const row = preview.operations[index]
    return row.valid === true && (operation.type !== 'ADJUSTMENT'
      || (Number.isSafeInteger(row.inventoryVersion) && row.inventoryVersion >= -1))
  })) return null

  return operations.map((operation, index) => operation.type === 'ADJUSTMENT'
    ? { ...operation, expectedInventoryVersion: preview.operations[index].inventoryVersion }
    : { ...operation })
}

export function isStaleInventoryPreview(error) {
  return error?.status === 409 && error.code === 'INVENTORY_PREVIEW_STALE'
}

export function isInventoryExecutionRejection(error) {
  return error?.hasApiMessage === true && [400, 403, 404, 409].includes(error.status)
}
