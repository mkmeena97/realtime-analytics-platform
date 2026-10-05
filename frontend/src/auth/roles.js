/** Every user also has VIEWER; show it only when it is the user's only role. */
export function displayRoles(roles) {
  const higher = roles.filter((role) => role !== 'VIEWER')
  return higher.length > 0 ? higher : roles
}

/** Analysts and Admins can upload, discard originals and delete. */
export function canEditData(roles) {
  return roles.includes('ADMIN') || roles.includes('ANALYST')
}
