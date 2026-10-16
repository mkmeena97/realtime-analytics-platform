import { useState } from 'react'
import {
  Alert, Box, Button, Checkbox, Dialog, DialogActions, DialogContent, DialogTitle, FormControlLabel,
  FormHelperText, LinearProgress, Stack, TextField, Typography,
} from '@mui/material'
import api from '../api/client.js'

const ACCEPT = '.csv,.txt,.tsv,.xlsx,.xls,.json,.ndjson,.jsonl,.docx,.md,.markdown'
const MAX_BYTES = 100 * 1024 * 1024

const isExcel = (file) => /\.(xlsx|xls)$/i.test(file?.name ?? '')
/** Word and Markdown files: their tables are the data. */
const isDocument = (file) => /\.(docx|md|markdown)$/i.test(file?.name ?? '')

export function formatBytes(bytes) {
  if (bytes == null) return ''
  if (bytes < 1024) return `${bytes} B`
  if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(1)} KB`
  return `${(bytes / (1024 * 1024)).toFixed(1)} MB`
}

export default function UploadDialog({ open, onClose, onUploaded }) {
  const [file, setFile] = useState(null)
  const [name, setName] = useState('')
  const [sheet, setSheet] = useState('')
  const [table, setTable] = useState('')
  const [keepOriginal, setKeepOriginal] = useState(false)
  const [progress, setProgress] = useState(null)
  const [error, setError] = useState('')

  const reset = () => {
    setFile(null); setName(''); setSheet(''); setTable(''); setKeepOriginal(false); setProgress(null); setError('')
  }

  const close = () => {
    if (progress !== null) return // upload in progress
    reset()
    onClose()
  }

  const pickFile = (event) => {
    const picked = event.target.files?.[0] ?? null
    setError('')
    if (picked && picked.size > MAX_BYTES) {
      setFile(null)
      setError('Files can be at most 100 MB.')
      return
    }
    setFile(picked)
    if (picked && !name) setName(picked.name.replace(/\.[^.]+$/, ''))
  }

  const submit = async (event) => {
    event.preventDefault()
    if (!file) return
    const form = new FormData()
    form.append('file', file)
    form.append('name', name.trim())
    form.append('keepOriginal', String(keepOriginal))
    if (isExcel(file) && sheet.trim()) form.append('sheet', sheet.trim())
    if (isDocument(file) && table.trim()) form.append('table', table.trim())
    setError('')
    setProgress(0)
    try {
      const { data } = await api.post('/datasources/upload', form, {
        timeout: 0,
        onUploadProgress: (e) => e.total && setProgress(Math.round((e.loaded * 100) / e.total)),
      })
      reset()
      onUploaded(data)
    } catch (err) {
      setProgress(null)
      setError(err.response?.data?.detail ?? 'The upload failed. Please check your connection and try again.')
    }
  }

  return (
    <Dialog open={open} onClose={close} fullWidth maxWidth="sm">
      <form onSubmit={submit}>
        <DialogTitle>Upload a file</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            {error && <Alert severity="error">{error}</Alert>}
            <Box>
              <Button variant="outlined" component="label" disabled={progress !== null}>
                Choose file
                <input hidden type="file" accept={ACCEPT} onChange={pickFile} data-testid="file-input" />
              </Button>
              <Typography variant="body2" sx={{ mt: 1 }} color={file ? 'text.primary' : 'text.secondary'}>
                {file ? `${file.name} (${formatBytes(file.size)})` : 'CSV, Excel, JSON, Word (.docx), Markdown or text, up to 100 MB'}
              </Typography>
            </Box>
            <TextField
              label="Name" value={name} onChange={(e) => setName(e.target.value)}
              inputProps={{ maxLength: 200 }} helperText="How this data source is listed" fullWidth
            />
            {isExcel(file) && (
              <TextField
                label="Sheet" value={sheet} onChange={(e) => setSheet(e.target.value)}
                helperText="Leave empty to use the first sheet" fullWidth
              />
            )}
            {isDocument(file) && (
              <TextField
                label="Table" value={table} onChange={(e) => setTable(e.target.value.replace(/\D/g, ''))}
                inputProps={{ inputMode: 'numeric', maxLength: 3 }} fullWidth
                helperText="The data is read from a table in the document, column names in its first row. Leave empty for the first table, or type 2 for the second, and so on."
              />
            )}
            <Box>
              <FormControlLabel
                control={<Checkbox checked={keepOriginal} onChange={(e) => setKeepOriginal(e.target.checked)} />}
                label="Keep a copy of the original file"
              />
              <FormHelperText sx={{ mt: -0.5, ml: 4 }}>
                {keepOriginal
                  ? 'You can download it later, or discard it at any time.'
                  : 'After conversion only the processed data is kept, which uses less storage. You will not be able to download the original.'}
              </FormHelperText>
            </Box>
            {progress !== null && (
              <Box>
                <LinearProgress variant="determinate" value={progress} aria-label="Upload progress" />
                <Typography variant="caption" color="text.secondary">
                  {progress < 100 ? `Uploading… ${progress}%` : 'Upload complete, starting processing…'}
                </Typography>
              </Box>
            )}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={close} disabled={progress !== null}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={!file || progress !== null}>Upload</Button>
        </DialogActions>
      </form>
    </Dialog>
  )
}
