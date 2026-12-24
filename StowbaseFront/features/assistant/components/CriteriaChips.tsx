import { useState } from 'react';
import type { MouseEvent } from 'react';
import { Chip, Menu, MenuItem, Stack } from '@mui/material';
import ArrowDropDownIcon from '@mui/icons-material/ArrowDropDown';
import { useTranslations } from 'use-intl';
import {
    CRITERIA_CHIPS,
    hasChip,
    isDefaultSort,
    withOwner,
    withoutChip,
} from '@/features/assistant/utils/assistantCriteria';
import type { AssistantCriteria, CriteriaChip } from '@/features/assistant/utils/assistantCriteria';

type CriteriaChipsProps = {
    criteria: AssistantCriteria;
    onChange: (criteria: AssistantCriteria) => void;
    disabled?: boolean;
};

// 이름만 있는 기간 — 최근 N일·직접 지정은 날짜로만 보여 준다
const NAMED_PERIODS = new Set<AssistantCriteria['period']>([
    'TODAY',
    'YESTERDAY',
    'THIS_WEEK',
    'LAST_WEEK',
    'THIS_MONTH',
    'LAST_MONTH',
    'THIS_YEAR',
    'LAST_YEAR',
]);

const dateRange = ({ from, to }: Pick<AssistantCriteria, 'from' | 'to'>) =>
    from === to ? `${from}` : `${from} ~ ${to}`;

/**
 * 찾기 조건 칩 — 서버가 알아들은 조건을 그대로 보여 주고, 지우거나(✕) 동명이인 중 한 명을 고르면
 * onChange(새 조건) 로 LLM 없이 다시 찾는다(docs/design/ai-assistant-nl-search.md §5).
 * 지난 턴의 칩도 누를 수 있다 — 그 조건에서 새 턴. disabled 면 보기만.
 */
export default function CriteriaChips({
    criteria,
    onChange,
    disabled = false,
}: CriteriaChipsProps) {
    const t = useTranslations();
    const [ownerMenu, setOwnerMenu] = useState<HTMLElement | null>(null);

    const present = CRITERIA_CHIPS.filter(chip => hasChip(criteria, chip));
    // 마지막 조건은 지울 수 없다 — 빈 조건은 "전부" 라서 서버가 거절한다
    const removable = !disabled && present.length > 1;
    const remove = (chip: CriteriaChip) =>
        removable ? () => onChange(withoutChip(criteria, chip)) : undefined;

    const owners = criteria.owners ?? [];
    // 보이는 칩만 문구를 만든다 — 없는 조건의 키(fileTypeFilter.undefined 등)를 찾지 않게
    const labels: Record<CriteriaChip, () => string> = {
        keyword: () => `🔤 ${criteria.keyword}`,
        fileType: () => `📄 ${t(`fileTypeFilter.${criteria.fileType?.toLowerCase()}`)}`,
        resourceType: () => `📁 ${t(`assistant.criteria.resourceType.${criteria.resourceType}`)}`,
        owner: () =>
            `👤 ${
                owners.length === 0
                    ? t('assistant.criteria.ownerUnmatched', { owner: criteria.ownerQuery ?? '' })
                    : owners.length === 1
                      ? (owners[0].name ?? owners[0].userId)
                      : t('assistant.criteria.ownerMany', {
                            owner: owners[0].name ?? owners[0].userId ?? '',
                            count: owners.length - 1,
                        })
            }`,
        period: () =>
            `📅 ${t('assistant.criteria.modified', {
                period: NAMED_PERIODS.has(criteria.period)
                    ? `${t(`assistant.period.${criteria.period}`)} (${dateRange(criteria)})`
                    : dateRange(criteria),
            })}`,
    };

    return (
        <Stack
            direction="row"
            gap={0.75}
            flexWrap="wrap"
            aria-label={t('assistant.criteria.label')}
            data-testid="criteria-chips"
        >
            {present.map(chip => (
                <Chip
                    key={chip}
                    size="small"
                    variant="outlined"
                    label={labels[chip]()}
                    color={chip === 'owner' && owners.length === 0 ? 'error' : 'default'}
                    onDelete={remove(chip)}
                    // 동명이인 — 눌러서 한 명만 남긴다
                    {...(chip === 'owner' &&
                        owners.length > 1 &&
                        !disabled && {
                            icon: <ArrowDropDownIcon />,
                            onClick: (e: MouseEvent<HTMLDivElement>) =>
                                setOwnerMenu(e.currentTarget),
                            'aria-haspopup': 'menu',
                        })}
                />
            ))}
            {!isDefaultSort(criteria) && (
                <Chip
                    size="small"
                    variant="outlined"
                    label={`↕ ${t(`assistant.criteria.sort.${criteria.sortBy}`)} ${t(
                        `assistant.criteria.order.${criteria.sortOrder ?? 'DESC'}`
                    )}`}
                    onDelete={disabled ? undefined : () => onChange(withoutChip(criteria, 'sort'))}
                />
            )}
            <Menu anchorEl={ownerMenu} open={!!ownerMenu} onClose={() => setOwnerMenu(null)}>
                {owners.map(owner => (
                    <MenuItem
                        key={owner.userId}
                        onClick={() => {
                            setOwnerMenu(null);
                            onChange(withOwner(criteria, owner));
                        }}
                    >
                        {owner.name ? `${owner.name} (${owner.userId})` : owner.userId}
                    </MenuItem>
                ))}
            </Menu>
        </Stack>
    );
}
