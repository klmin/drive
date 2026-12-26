import { crc32 } from 'node:zlib';
import type { UploadFile } from './app';

const XML = '<?xml version="1.0" encoding="UTF-8" standalone="yes"?>';
const OFFICE = 'http://schemas.openxmlformats.org/officeDocument/2006/relationships';
const PACKAGE = 'http://schemas.openxmlformats.org/package/2006';
const SHEET = 'http://schemas.openxmlformats.org/spreadsheetml/2006/main';
const MIME = 'application/vnd.openxmlformats-officedocument.spreadsheetml';

/** 압축하지 않은 zip */
function zip(files: Record<string, string>): Buffer {
    const locals: Buffer[] = [];
    const entries: Buffer[] = [];
    let offset = 0;
    for (const [path, text] of Object.entries(files)) {
        const name = Buffer.from(path);
        const data = Buffer.from(text);
        const meta = Buffer.alloc(26); // 필요 버전(2)·플래그·방식·시각·날짜, crc(4), 크기 둘(8), 이름 길이(2)·추가(2)
        meta.writeUInt16LE(20, 0);
        meta.writeUInt16LE(0x21, 8);
        meta.writeUInt32LE(crc32(data), 10);
        meta.writeUInt32LE(data.length, 14);
        meta.writeUInt32LE(data.length, 18);
        meta.writeUInt16LE(name.length, 22);
        const local = Buffer.concat([Buffer.from('PK\x03\x04'), meta, name, data]);
        const position = Buffer.alloc(14);
        position.writeUInt32LE(offset, 10);
        entries.push(Buffer.concat([Buffer.from('PK\x01\x02\x14\x00'), meta, position, name]));
        locals.push(local);
        offset += local.length;
    }
    const directory = Buffer.concat(entries);
    const end = Buffer.alloc(18);
    end.writeUInt16LE(entries.length, 4);
    end.writeUInt16LE(entries.length, 6);
    end.writeUInt32LE(directory.length, 8);
    end.writeUInt32LE(offset, 12);
    return Buffer.concat([...locals, directory, Buffer.from('PK\x05\x06'), end]);
}

/** 시트가 하나인 엑셀 파일. 값에 XML 특수 문자는 쓰지 않는다 */
export function xlsxFile(name: string, sheet: string, rows: string[][]): UploadFile {
    const cells = rows
        .map(
            (row, r) =>
                `<row r="${r + 1}">${row
                    .map(
                        (value, c) =>
                            `<c r="${String.fromCharCode(65 + c)}${r + 1}" t="inlineStr"><is><t>${value}</t></is></c>`
                    )
                    .join('')}</row>`
        )
        .join('');
    const buffer = zip({
        '[Content_Types].xml': `${XML}<Types xmlns="${PACKAGE}/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Override PartName="/xl/workbook.xml" ContentType="${MIME}.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="${MIME}.worksheet+xml"/></Types>`,
        '_rels/.rels': `${XML}<Relationships xmlns="${PACKAGE}/relationships"><Relationship Id="r1" Type="${OFFICE}/officeDocument" Target="xl/workbook.xml"/></Relationships>`,
        'xl/workbook.xml': `${XML}<workbook xmlns="${SHEET}" xmlns:r="${OFFICE}"><sheets><sheet name="${sheet}" sheetId="1" r:id="r1"/></sheets></workbook>`,
        'xl/_rels/workbook.xml.rels': `${XML}<Relationships xmlns="${PACKAGE}/relationships"><Relationship Id="r1" Type="${OFFICE}/worksheet" Target="worksheets/sheet1.xml"/></Relationships>`,
        'xl/worksheets/sheet1.xml': `${XML}<worksheet xmlns="${SHEET}"><sheetData>${cells}</sheetData></worksheet>`,
    });
    return { name, mimeType: `${MIME}.sheet`, buffer };
}
