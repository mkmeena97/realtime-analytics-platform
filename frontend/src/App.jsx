import { Navigate, Route, Routes } from 'react-router-dom'
import HomePage from './pages/HomePage.jsx'
import DataSourcesPage from './pages/DataSourcesPage.jsx'
import DataTablePage from './table/DataTablePage.jsx'
import ChartsPage from './charts/ChartsPage.jsx'
import ChartBuilderPage from './charts/ChartBuilderPage.jsx'
import ProtectedRoute from './auth/ProtectedRoute.jsx'
import DashboardsPage from './dashboards/DashboardsPage.jsx'
import DashboardPage from './dashboards/DashboardPage.jsx'
import SharedDashboardPage from './dashboards/SharedDashboardPage.jsx'
import AlertsPage from './alerts/AlertsPage.jsx'
import ReportsPage from './reports/ReportsPage.jsx'

export default function App() {
  return (
    <Routes>
      <Route element={<ProtectedRoute />}>
        <Route path="/" element={<HomePage />} />
        <Route path="/sources" element={<DataSourcesPage />} />
        <Route path="/sources/:id" element={<DataTablePage />} />
        <Route path="/charts" element={<ChartsPage />} />
        <Route path="/charts/new" element={<ChartBuilderPage />} />
        <Route path="/charts/:id" element={<ChartBuilderPage />} />
        <Route path="/dashboards" element={<DashboardsPage />} />
        <Route path="/dashboards/:id" element={<DashboardPage />} />
        <Route path="/shared/:id" element={<SharedDashboardPage />} />
        <Route path="/alerts" element={<AlertsPage />} />
        <Route path="/reports" element={<ReportsPage />} />
      </Route>
      <Route path="*" element={<Navigate to="/" replace />} />
    </Routes>
  )
}
