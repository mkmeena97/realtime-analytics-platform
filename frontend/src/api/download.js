import api from './client.js'

/** The file name from a Content-Disposition header (prefers the UTF-8 form). */
export function fileNameFrom(disposition, fallback) {
  if (!disposition) return fallback
  const utf8 = /filename\*=UTF-8''([^;]+)/i.exec(disposition)
  if (utf8) {
    try {
      return decodeURIComponent(utf8[1].trim().replace(/^"|"$/g, ''))
    } catch {
      // fall through to the plain form
    }
  }
  const plain = /filename="?([^";]+)"?/i.exec(disposition)
  return plain ? plain[1].trim() : fallback
}

/** Hands a Blob to the browser as a download. */
export function saveBlob(blob, name) {
  const url = URL.createObjectURL(blob)
  const link = document.createElement('a')
  link.href = url
  link.download = name
  document.body.appendChild(link)
  link.click()
  link.remove()
  setTimeout(() => URL.revokeObjectURL(url), 10000)
}

/** Reads the reason out of an error answer that arrived as a Blob. */
async function reason(err, fallback) {
  const data = err.response?.data
  if (data instanceof Blob) {
    try {
      const problem = JSON.parse(await data.text())
      if (problem?.detail) return problem.detail
    } catch {
      // not JSON
    }
  }
  if (err.code === 'ECONNABORTED') return 'The download took too long. Try a smaller selection.'
  if (!err.response) return 'The server could not be reached. Please try again.'
  return fallback
}

/**
 * Downloads a file from the API and saves it.
 *
 * @returns the response headers (e.g. x-export-rows, x-export-truncated)
 */
export async function download({ method = 'get', url, params, data, fallbackName = 'download' }) {
  try {
    const response = await api.request({ method, url, params, data, responseType: 'blob', timeout: 180000 })
    saveBlob(response.data, fileNameFrom(response.headers['content-disposition'], fallbackName))
    return response.headers
  } catch (err) {
    throw new Error(await reason(err, 'The download did not work. Please try again.'))
  }
}
