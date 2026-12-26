import { Box, Stack, Table, TableBody, TableCell, TableRow, Typography } from '@mui/material';
import { useTranslations } from 'use-intl';
import ChangeText from '@/features/drive/components/dialog/ChangeText';
import palette from '@/shared/theme/palette';
import type { Schemas } from '@/types/api';

type Sheet = Schemas['VersionSheetChange'];
type Row = Schemas['VersionSheetRow'];

const cellSx = {
    px: 1.5,
    py: 1,
    border: `1px solid ${palette.btn_border}`,
    verticalAlign: 'top',
    whiteSpace: 'pre-wrap',
    wordBreak: 'break-word',
} as const;

/** 엑셀에서 바뀐 곳 — 시트마다 바뀐 행을 표로. 칸마다 열 이름을 붙인다(행마다 보이는 열이 다르다) */
export default function SheetChanges({ sheets }: { sheets: Sheet[] }) {
    const t = useTranslations('versionCompare');

    const rowLabel = ({ beforeRow, afterRow }: Row) => {
        if (beforeRow == null) return t('rowInserted', { row: String(afterRow) });
        if (afterRow == null) return t('rowDeleted', { row: String(beforeRow) });
        return beforeRow === afterRow
            ? t('row', { row: String(afterRow) })
            : t('rowMoved', { before: String(beforeRow), after: String(afterRow) });
    };

    const sheetNote = ({ type, previousName }: Sheet) => {
        if (type === 'INSERTED') return t('sheetInserted');
        if (type === 'DELETED') return t('sheetDeleted');
        return previousName ? t('sheetRenamed', { name: previousName }) : null;
    };

    return sheets.map((sheet, index) => {
        const note = sheetNote(sheet);
        return (
            <Box key={index} component="section" aria-label={sheet.name}>
                <Stack direction="row" gap={1} alignItems="baseline" mb={1}>
                    <Typography variant="body6" color="text_100" component="h3">
                        {sheet.name}
                    </Typography>
                    {note && (
                        <Typography variant="body9" color="text_60">
                            {note}
                        </Typography>
                    )}
                </Stack>
                {sheet.columns.map(({ type, column, header, cells }, i) => (
                    <Typography key={i} variant="body8" color="text_80" component="div" mb={1}>
                        {t(type === 'INSERTED' ? 'columnInserted' : 'columnDeleted', {
                            column,
                            count: cells,
                        })}{' '}
                        <ChangeText segment={{ type, text: header }} />
                    </Typography>
                ))}
                {sheet.rows.length > 0 && (
                    <Box sx={{ overflowX: 'auto' }}>
                        <Table size="small" sx={{ width: 'auto' }}>
                            <TableBody>
                                {sheet.rows.map((row, i) => (
                                    <TableRow key={i}>
                                        <TableCell component="th" scope="row" sx={cellSx}>
                                            <Typography
                                                variant="body9"
                                                color="text_60"
                                                whiteSpace="nowrap"
                                            >
                                                {rowLabel(row)}
                                            </Typography>
                                        </TableCell>
                                        {row.cells.map(({ column, segments }) => (
                                            <TableCell key={column} sx={cellSx}>
                                                <Typography
                                                    variant="body9"
                                                    color="text_60"
                                                    component="div"
                                                >
                                                    {column}
                                                </Typography>
                                                <Typography
                                                    variant="body8"
                                                    color="text_80"
                                                    component="div"
                                                    minWidth={48}
                                                    maxWidth={280}
                                                >
                                                    {segments.map((segment, s) => (
                                                        <ChangeText key={s} segment={segment} />
                                                    ))}
                                                </Typography>
                                            </TableCell>
                                        ))}
                                    </TableRow>
                                ))}
                            </TableBody>
                        </Table>
                    </Box>
                )}
            </Box>
        );
    });
}
