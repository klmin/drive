// loader.test.mjs 전용 — 로더가 .ts(타입 표기·import type)를 읽는지 확인한다
import type { Answer } from '@/tests/scripts/support/fixture-types';

export const answer = (value: number): Answer => ({ value: value * 2 });
