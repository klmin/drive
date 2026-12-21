'use client';

import { createContext, useContext } from 'react';
import type { Schemas } from '@/types/api';

/** 로그인 사용자 — 공개 공유 페이지처럼 Provider 밖이거나 로그인 전이면 null */
export type User = Schemas['UserResponse'];

export const UserContext = createContext<User | null>(null);

export const useUser = (): User | null => useContext(UserContext);
