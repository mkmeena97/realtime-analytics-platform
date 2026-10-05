import { createContext, useContext, useEffect, useMemo, useState } from 'react'
import api from '../api/client.js'

const AuthContext = createContext(null)

/**
 * Loads the signed-in user from the gateway. If there is no session, the API client's 401
 * handler sends the browser to Keycloak, so the app never shows its own login form.
 */
export function AuthProvider({ children }) {
  const [user, setUser] = useState(null)
  const [error, setError] = useState(false)

  useEffect(() => {
    api.get('/me')
      .then((res) => setUser(res.data))
      .catch((err) => {
        if (err.response?.status !== 401) setError(true)
      })
  }, [])

  const value = useMemo(() => ({ user, error, loading: !user && !error }), [user, error])
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('useAuth must be used inside AuthProvider')
  return ctx
}
