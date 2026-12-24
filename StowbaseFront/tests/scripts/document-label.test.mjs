import { register } from 'node:module';
import { readFileSync } from 'node:fs';
import test from 'node:test';
import assert from 'node:assert/strict';

register('./support/hooks.mjs', import.meta.url);
const { DocumentTags, DocumentTypes } = await import('@/shared/constants/FILTER');
const { buildClearQuery, buildFilterQuery } = await import('@/shared/utils/queryString');

const json = path => JSON.parse(readFileSync(new URL(path, import.meta.url), 'utf8'));
const labels = json('../../../docs/openapi/stowbase-api.json').components.schemas.Labels.properties;
const values = schema => schema.enum.filter(value => value !== null);

test('분류 목록과 세 언어의 이름이 서버 목록과 같다', () => {
    const types = values(labels.type);
    const tags = values(labels.tags.items);
    assert.deepEqual(DocumentTypes, types);
    assert.deepEqual(DocumentTags, tags);
    for (const language of ['ko', 'en', 'es']) {
        const { documentLabel } = json(`../../messages/${language}.json`);
        assert.deepEqual(Object.keys(documentLabel.type), types, language);
        assert.deepEqual(Object.keys(documentLabel.tag), tags, language);
    }
});

test('분류 필터는 dt·tg 로 싣고 초기화하면 빠진다', () => {
    let query = buildFilterQuery({ sk: '계약' }, 'documentType', 'CONTRACT');
    query = buildFilterQuery(query, 'documentTag', 'LEGAL');
    assert.deepEqual(query, { sk: '계약', dt: 'CONTRACT', tg: 'LEGAL' });
    assert.deepEqual(buildFilterQuery(query, 'documentTag', undefined), {
        sk: '계약',
        dt: 'CONTRACT',
    });
    assert.deepEqual(buildClearQuery(query), { sk: '계약' });
});
