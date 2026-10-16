import { Box, Stack, Typography } from '@mui/material'

/** Title, one line saying what the page is for, and the page's actions on the right. */
export default function PageHeader({ title, description, actions, back, flush = false }) {
  return (
    <Box sx={{ mb: flush ? 0 : 3 }}>
      {back}
      <Stack direction={{ xs: 'column', sm: 'row' }} spacing={2} justifyContent="space-between"
        alignItems={{ xs: 'flex-start', sm: 'flex-end' }}>
        <Box sx={{ minWidth: 0 }}>
          {typeof title === 'string' ? <Typography variant="h1">{title}</Typography> : title}
          {description && (
            <Typography color="text.secondary" sx={{ mt: 0.5, maxWidth: '70ch' }}>{description}</Typography>
          )}
        </Box>
        {actions && <Stack direction="row" spacing={1} sx={{ flexShrink: 0, flexWrap: 'wrap' }}>{actions}</Stack>}
      </Stack>
    </Box>
  )
}
