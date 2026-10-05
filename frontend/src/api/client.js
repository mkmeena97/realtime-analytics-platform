import axios from 'axios'

// Authentication is a session cookie set by the API Gateway. It is httpOnly, so this code never
// sees a token. For POST/PUT/DELETE, axios copies the XSRF-TOKEN cookie into the X-XSRF-TOKEN
// header automatically (same-origin requests), which the gateway checks.
const api = axios.create({
  baseURL: '/api',
  timeout: 15000,
  xsrfCookieName: 'XSRF-TOKEN',
  xsrfHeaderName: 'X-XSRF-TOKEN',
})

export const LOGIN_URL = '/oauth2/authorization/keycloak'

export function startLogin() {
  window.location.assign(LOGIN_URL)
}

api.interceptors.response.use(
  (response) => response,
  (error) => {
    // Session expired or missing: start a fresh login through the gateway.
    if (error.response?.status === 401) startLogin()
    return Promise.reject(error)
  },
)

/** Logout is a real form POST, so the gateway can redirect the browser to Keycloak's logout page. */
export function logout() {
  const csrf = document.cookie
    .split('; ')
    .find((row) => row.startsWith('XSRF-TOKEN='))
    ?.split('=')[1]
  const form = document.createElement('form')
  form.method = 'POST'
  form.action = '/logout'
  if (csrf) {
    const input = document.createElement('input')
    input.type = 'hidden'
    input.name = '_csrf'
    input.value = decodeURIComponent(csrf)
    form.appendChild(input)
  }
  document.body.appendChild(form)
  form.submit()
}

export default api
