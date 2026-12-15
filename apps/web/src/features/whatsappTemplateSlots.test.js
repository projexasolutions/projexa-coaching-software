import test from 'node:test';
import assert from 'node:assert/strict';
import {variableIndexes,slotsFor,parseMapping,previewText} from './whatsappTemplateSlots.js';
test('extracts canonical indexes from real Meta placeholder text and deduplicates',()=>{
 assert.deepEqual(variableIndexes('Hello {{1}} and {{2}}, again {{1}}; invalid {{21}}'),[1,2]);
});
test('extracts distinct body, header and URL button component slots',()=>{
 assert.deepEqual(slotsFor([{type:'HEADER',text:'{{1}}'},{type:'BODY',text:'{{1}} {{2}} {{1}}'},{type:'BUTTONS',buttons:[{type:'URL',url:'https://x/{{1}}'},{type:'PHONE_NUMBER',text:'Call'}]}]),['HEADER_1','BODY_1','BODY_2','BUTTON_0_URL_1']);
});
test('mapping parser accepts only object string entries and handles malformed JSON',()=>{
 assert.deepEqual(parseMapping('{"BODY_1":"student_name","x":2}'),{BODY_1:'student_name'});
 assert.deepEqual(parseMapping('{invalid'),{});
 assert.deepEqual(parseMapping('[]'),{});
});
test('preview renders persisted logical keys with sample fallback',()=>{
 assert.equal(previewText('Hi {{1}} due {{2}}','BODY',{BODY_1:'student_name'}),'Hi [BODY_1: student_name] due [BODY_2: Sample value 2]');
});