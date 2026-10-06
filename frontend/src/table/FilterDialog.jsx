import { useState } from 'react'
import {
  Button, Dialog, DialogActions, DialogContent, DialogTitle, MenuItem, Stack, TextField,
} from '@mui/material'
import {
  OPERATOR_LABELS, inputTypeFor, needsValue, operatorsFor, toApiFilter,
} from './tableFormat.js'

export default function FilterDialog({ open, columns, onClose, onAdd }) {
  const [column, setColumn] = useState('')
  const [operator, setOperator] = useState('')
  const [value, setValue] = useState('')

  const type = columns.find((c) => c.name === column)?.type
  const operators = type ? operatorsFor(type) : []

  const reset = () => { setColumn(''); setOperator(''); setValue('') }
  const close = () => { reset(); onClose() }

  const chooseColumn = (name) => {
    const nextType = columns.find((c) => c.name === name)?.type
    setColumn(name)
    setOperator(operatorsFor(nextType)[0])
    setValue(nextType === 'BOOLEAN' ? 'true' : '')
  }

  const valueMissing = needsValue(operator) && String(value).trim() === ''

  const submit = (event) => {
    event.preventDefault()
    if (!column || !operator || valueMissing) return
    onAdd(toApiFilter(column, operator, value))
    reset()
  }

  const valueInput = () => {
    if (!column || !needsValue(operator)) return null
    if (type === 'BOOLEAN') {
      return (
        <TextField select label="Value" value={value} onChange={(e) => setValue(e.target.value)} fullWidth>
          <MenuItem value="true">Yes</MenuItem>
          <MenuItem value="false">No</MenuItem>
        </TextField>
      )
    }
    if (operator === 'IN') {
      return (
        <TextField
          label="Values" value={value} onChange={(e) => setValue(e.target.value)} fullWidth autoFocus
          helperText="Separate values with commas"
        />
      )
    }
    return (
      <TextField
        label="Value" type={inputTypeFor(type)} value={value} onChange={(e) => setValue(e.target.value)}
        fullWidth autoFocus slotProps={{ inputLabel: { shrink: true }, htmlInput: { step: 'any' } }}
      />
    )
  }

  return (
    <Dialog open={open} onClose={close} fullWidth maxWidth="xs">
      <form onSubmit={submit}>
        <DialogTitle>Add a filter</DialogTitle>
        <DialogContent>
          <Stack spacing={2} sx={{ pt: 1 }}>
            <TextField select label="Column" value={column} onChange={(e) => chooseColumn(e.target.value)} fullWidth>
              {columns.map((c) => <MenuItem key={c.name} value={c.name}>{c.name}</MenuItem>)}
            </TextField>
            {column && (
              <TextField select label="Condition" value={operator} onChange={(e) => setOperator(e.target.value)} fullWidth>
                {operators.map((op) => <MenuItem key={op} value={op}>{OPERATOR_LABELS[op]}</MenuItem>)}
              </TextField>
            )}
            {valueInput()}
          </Stack>
        </DialogContent>
        <DialogActions>
          <Button onClick={close}>Cancel</Button>
          <Button type="submit" variant="contained" disabled={!column || !operator || valueMissing}>Add filter</Button>
        </DialogActions>
      </form>
    </Dialog>
  )
}
