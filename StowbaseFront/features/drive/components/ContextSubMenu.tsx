import { useEffect, useLayoutEffect, useRef, useState } from 'react';
import type { CSSProperties, HTMLAttributes, MouseEvent, ReactNode } from 'react';
import { Box, Menu, MenuItem, Stack, Typography } from '@mui/material';
import type { MenuItemProps } from '@mui/material';
import palette from '@/shared/theme/palette';

/**
 * 하위 메뉴 자리 — 지금은 시험용 항목만 그린다(ContextMenu 의 하위 메뉴 항목에 마우스를 올리면 뜬다).
 * 실제 메뉴 항목을 그리던 코드는 호출되지 않아(주석 처리) TS 로 옮기며 지웠다. 하위 메뉴를 채울 때 새로 만든다.
 */

const menuStyles: CSSProperties = {
    position: 'fixed',
    zIndex: 1199,
    minWidth: 220,
    borderRadius: '6px',
    boxShadow: `0 1px 10px 0 ${palette.divider_12}`,
    border: `1px solid ${palette.control_border_normal}`,
    backgroundColor: palette.btn_white_bg_normal,
    padding: '8px 0',
    listStyle: 'none',
    margin: 0,
};

type CustomMenuItemProps = Omit<MenuItemProps, 'children'> & {
    text: ReactNode;
    keyText?: ReactNode;
    img?: ReactNode;
    isSubMenu?: boolean;
};

function CustomMenuItem({ text, keyText, img, isSubMenu, ...props }: CustomMenuItemProps) {
    const [anchorEl, setAnchorEl] = useState<HTMLElement | null>(null);
    const timeoutRef = useRef<ReturnType<typeof setTimeout> | undefined>(undefined);

    const handleMenuOpen = (event: MouseEvent<HTMLElement>) => {
        clearTimeout(timeoutRef.current);
        if (isSubMenu) {
            setAnchorEl(event.currentTarget);
        }
    };

    const handleMenuClose = () => {
        timeoutRef.current = setTimeout(() => {
            setAnchorEl(null);
        }, 100);
    };

    const handleSubMenuEnter = () => {
        clearTimeout(timeoutRef.current);
    };

    return (
        <>
            <MenuItem
                {...props}
                sx={{ width: '100%', px: 3 }}
                onMouseEnter={handleMenuOpen}
                onMouseLeave={handleMenuClose}
            >
                <Stack
                    sx={{ width: '100%' }}
                    direction={'row'}
                    justifyContent={'space-between'}
                    alignItems={'center'}
                >
                    <Stack
                        direction={'row'}
                        justifyContent={'center'}
                        alignItems={'center'}
                        gap={2.5}
                    >
                        {img ? img : <Box sx={{ width: 20 }} />}
                        <Typography variant={'body5'} color={'text_80'}>
                            {text}
                        </Typography>
                    </Stack>
                    <Typography variant={'body9'} color={'text_60'}>
                        {keyText}
                    </Typography>
                </Stack>
            </MenuItem>
            <Menu
                anchorEl={anchorEl}
                open={Boolean(anchorEl)}
                onClose={() => setAnchorEl(null)}
                PaperProps={{
                    sx: {
                        ml: 1,
                        borderRadius: '6px',
                        boxShadow: `0 1px 10px 0 ${palette.divider_12}`,
                        border: `1px solid ${palette.control_border_normal}`,
                        minWidth: 220,
                    },
                    onMouseEnter: handleSubMenuEnter,
                    onMouseLeave: handleMenuClose,
                }}
                anchorOrigin={{
                    vertical: 'top',
                    horizontal: 'right',
                }}
                transformOrigin={{
                    vertical: 'top',
                    horizontal: 'left',
                }}
                MenuListProps={{
                    'aria-labelledby': 'basic-button',
                }}
            >
                <MenuItem>test</MenuItem>
                <MenuItem>test</MenuItem>
            </Menu>
        </>
    );
}

export type ContextSubMenuState = {
    visible: boolean;
    top: number;
    left: number;
    selectedRow?: unknown;
};

export type ContextSubMenuProps = HTMLAttributes<HTMLUListElement> & {
    menuState: ContextSubMenuState;
    onClose: () => void;
};

const StyledContextMenu = ({ menuState, onClose, ...props }: ContextSubMenuProps) => {
    const menuRef = useRef<HTMLUListElement>(null);
    const [position, setPosition] = useState({ top: menuState.top, left: menuState.left });

    // 메뉴 위치 보정
    useLayoutEffect(() => {
        if (!menuRef.current) return;

        const { offsetHeight, offsetWidth } = menuRef.current;
        const { innerHeight, innerWidth } = window;

        let top = menuState.top;
        let left = menuState.left;

        if (top + offsetHeight > innerHeight) {
            top = innerHeight - offsetHeight - 10;
        }

        if (left + offsetWidth > innerWidth) {
            left = innerWidth - offsetWidth - 324;
        } else {
            left = menuState.left + 4;
        }

        setPosition({ top, left });
    }, [menuState.top, menuState.left, menuState.visible]);

    useEffect(() => {
        const handleClickOutside = (event: globalThis.MouseEvent | TouchEvent) => {
            if (!(event.target instanceof Node)) return;
            if (menuRef.current && !menuRef.current.contains(event.target)) {
                onClose();
            }
        };

        if (menuState.visible) {
            document.addEventListener('mousedown', handleClickOutside);
            document.addEventListener('touchstart', handleClickOutside);
        }

        return () => {
            document.removeEventListener('mousedown', handleClickOutside);
            document.removeEventListener('touchstart', handleClickOutside);
        };
    }, [menuState.visible, onClose]);

    if (!menuState.visible) {
        return null;
    }

    return (
        <ul
            ref={menuRef}
            {...props}
            style={{
                ...menuStyles,
                zIndex: 1202,
                top: position.top,
                left: position.left,
            }}
        >
            <CustomMenuItem text={'test'} />
            <CustomMenuItem text={'test'} />
        </ul>
    );
};

export default StyledContextMenu;
