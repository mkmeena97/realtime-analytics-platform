import { useCallback, useEffect, useRef, useState } from 'react'
import { Link as RouterLink, useParams } from 'react-router-dom'
import {
  Alert, Box, Button, Chip, InputAdornment, LinearProgress, Link, Paper, Stack, Table, TableBody, TableCell,
  TableContainer, TableHead, TablePagination, TableRow, TableSortLabel, TextField, Typography,
} from '@mui/material'
import api from '../api/client.js'
import { download } from '../api/download.js'
import DownloadMenu from '../common/DownloadMenu.jsx'
import { useSourceVersion } from '../live/LiveContext.jsx'
import { useAuth } from '../auth/AuthContext.jsx'
import { canEditData } from '../auth/roles.js'
import AppLayout from '../layout/AppLayout.jsx'
import FilterDialog from './FilterDialog.jsx'
import { EMPTY, describeFilter, formatCell, isNumeric } from './tableFormat.js'

const SEARCH_DELAY_MS = 350
const PAGE_SIZES = [25, 50, 100]

const numberFormat = new Intl.NumberFormat()

export default function DataTablePage() {
  const { id } = useParams()
  const { user } = useAuth()
  const [page, setPage] = useState(0)
  const [size, setSize] = useState(50)
  const [sort, setSort] = useState(null) // { column, direction }
  const [searchInput, setSearchInput] = useState('')
  const [search, setSearch] = useState('')
  const [filters, setFilters] = useState([])
  const [filterOpen, setFilterOpen] = useState(false)
  const [result, setResult] = useState(null)
  const [loading, setLoading] = useState(true)
  const [error, setError] = useState('')
  const latestRequest = useRef(0)
  const dataVersion = useSourceVersion(id)

  // Wait until the user stops typing before searching.
  useEffect(() => {
    const timer = setTimeout(() => {
      setSearch(searchInput.trim())
      setPage(0)
    }, SEARCH_DELAY_MS)
    return () => clearTimeout(timer)
  }, [searchInput])

  const load = useCallback(() => {
    const requestId = ++latestRequest.current
    setLoading(true)
    const body = {
      page,
      size,
      sort: sort ? [sort] : [],
      search: search || null,
      filters,
    }
    api.post(`/analytics/sources/${id}/rows`, body)
      .then((res) => {
        if (requestId !== latestRequest.current) return // a newer request has been sent
        setResult(res.data)
        setError('')
      })
      .catch((err) => {
        if (requestId !== latestRequest.current) return
        setError(err.response?.data?.detail ?? 'The data could not be loaded. Please try again.')
      })
      .finally(() => {
        if (requestId === latestRequest.current) setLoading(false)
      })
  }, [id, page, size, sort, search, filters, dataVersion])

  useEffect(() => { load() }, [load])

  const toggleSort = (column) => {
    setPage(0)
    setSort((current) => {
      if (!current || current.column !== column) return { column, direction: 'ASC' }
      if (current.direction === 'ASC') return { column, direction: 'DESC' }
      return null
    })
  }

  const addFilter = (filter) => {
    setFilterOpen(false)
    setPage(0)
    setFilters((current) => [...current, filter])
  }

  const removeFilter = (index) => {
    setPage(0)
    setFilters((current) => current.filter((_, i) => i !== index))
  }

  const columns = result?.columns ?? []
  const narrowed = result && (search || filters.length > 0)

  return (
    <AppLayout maxWidth="xl">
      <Stack spacing={2}>
        <Link component={RouterLink} to="/sources" underline="hover">← Data sources</Link>
        <Stack direction="row" alignItems="flex-start" justifyContent="space-between" spacing={2}>
        <Box>
          <Typography variant="h5" component="h1">{result?.sourceName ?? 'Data'}</Typography>
          {result && (
            <Typography color="text.secondary">
              {numberFormat.format(result.totalRows)} {result.totalRows === 1 ? 'row' : 'rows'}
              {narrowed && result.sourceRows != null ? ` (filtered from ${numberFormat.format(result.sourceRows)})` : ''}
              {' · '}{columns.length} columns
            </Typography>
          )}
        </Box>
          <Stack direction="row" spacing={1} sx={{ flexShrink: 0 }}>
            {result && (
              <DownloadMenu items={['csv', 'xlsx'].map((format) => ({
                label: format === 'csv' ? 'CSV' : 'Excel',
                hint: narrowed ? 'The rows that match your search and filters' : 'Every row',
                run: async () => {
                  const headers = await download({
                    method: 'post', url: `/analytics/sources/${id}/rows/export`, params: { format },
                    data: { sort: sort ? [sort] : [], search: search || null, filters },
                    fallbackName: `${result.sourceName}.${format}`,
                  })
                  return headers['x-export-truncated'] === 'true'
                    ? `The file has the first ${numberFormat.format(Number(headers['x-export-rows']))} rows; add a filter to get the rest.`
                    : null
                },
              }))} />
            )}
            {canEditData(user.roles) && result && (
              <Button variant="contained" component={RouterLink} to={`/charts/new?source=${id}`}>Create chart</Button>
            )}
          </Stack>
        </Stack>

        <Stack direction={{ xs: 'column', sm: 'row' }} spacing={1} alignItems={{ sm: 'center' }}>
          <TextField
            size="small" placeholder="Search all columns" value={searchInput}
            onChange={(e) => setSearchInput(e.target.value)} sx={{ minWidth: 280 }}
            slotProps={{
              htmlInput: { 'aria-label': 'Search all columns', maxLength: 200 },
              input: { startAdornment: <InputAdornment position="start">⌕</InputAdornment> },
            }}
          />
          <Button variant="outlined" onClick={() => setFilterOpen(true)} disabled={columns.length === 0}>
            Add filter
          </Button>
          {filters.map((f, i) => (
            <Chip key={`${i}-${describeFilter(f)}`} label={describeFilter(f)} onDelete={() => removeFilter(i)} />
          ))}
        </Stack>

        {error && <Alert severity="error">{error}</Alert>}

        <Paper variant="outlined">
          <Box sx={{ height: 4 }}>{loading && <LinearProgress aria-label="Loading rows" />}</Box>
          <TableContainer sx={{ maxHeight: '65vh' }}>
            <Table stickyHeader size="small" aria-label={`Rows of ${result?.sourceName ?? 'data source'}`}>
              <TableHead>
                <TableRow>
                  {columns.map((c) => (
                    <TableCell key={c.name} align={isNumeric(c.type) ? 'right' : 'left'}
                      sortDirection={sort?.column === c.name ? sort.direction.toLowerCase() : false}
                      sx={{ fontWeight: 600, whiteSpace: 'nowrap' }}>
                      <TableSortLabel
                        active={sort?.column === c.name}
                        direction={sort?.column === c.name ? sort.direction.toLowerCase() : 'asc'}
                        onClick={() => toggleSort(c.name)}
                      >
                        {c.name}
                      </TableSortLabel>
                      <Typography variant="caption" color="text.secondary" component="div">
                        {c.type.toLowerCase()}
                      </Typography>
                    </TableCell>
                  ))}
                </TableRow>
              </TableHead>
              <TableBody>
                {result?.rows.map((row, r) => (
                  <TableRow key={page * size + r} hover>
                    {row.map((value, i) => {
                      const column = columns[i]
                      const text = formatCell(value, column.type)
                      return (
                        <TableCell key={column.name} align={isNumeric(column.type) ? 'right' : 'left'}
                          sx={{ whiteSpace: 'nowrap', maxWidth: 320, overflow: 'hidden', textOverflow: 'ellipsis',
                            color: text === EMPTY ? 'text.disabled' : undefined }}
                          title={text}>
                          {text}
                        </TableCell>
                      )
                    })}
                  </TableRow>
                ))}
              </TableBody>
            </Table>
          </TableContainer>
          {result && result.rows.length === 0 && !loading && (
            <Typography color="text.secondary" sx={{ p: 3, textAlign: 'center' }}>
              {narrowed ? 'No rows match your search and filters.' : 'This data source has no rows.'}
            </Typography>
          )}
          <TablePagination
            component="div"
            count={result?.totalRows ?? 0}
            page={result && page * size >= result.totalRows && result.totalRows > 0 ? 0 : page}
            rowsPerPage={size}
            rowsPerPageOptions={PAGE_SIZES}
            onPageChange={(_, next) => setPage(next)}
            onRowsPerPageChange={(e) => { setSize(Number(e.target.value)); setPage(0) }}
          />
        </Paper>
      </Stack>
      <FilterDialog open={filterOpen} columns={columns} onClose={() => setFilterOpen(false)} onAdd={addFilter} />
    </AppLayout>
  )
}
