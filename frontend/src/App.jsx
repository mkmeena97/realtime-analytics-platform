import { Navigate, Route, Routes } from 'react-router-dom'
import HomePage from './pages/HomePage.jsx'
import DataTablePage from './table/DataTablePage.jsx'
import ChartsPage from './charts/ChartsPage.jsx'
import ChartBuilderPage from './charts/ChartBuilderPage.jsx'
import ProtectedRoute from './auth/ProtectedRoute.jsx'

export default function App() {
  return (
    <Routes>
      <Route element={<ProtectedRoute />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/sources/:id" element={<DataTablePage />} />
        <Route path="/charts" element={<ChartsPage />} />
        <Route path="/charts/new" element={<ChartBuilderPage />} />
        <Route path="/charts/:id" element={<ChartBuilderPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
