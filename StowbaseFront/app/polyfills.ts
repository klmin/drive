// 지원 하한 브라우저(vite.config.mts 의 target)에 없는 내장 함수. target 은 문법만 낮춘다
import 'core-js/es/array/at';
import 'core-js/es/array/flat';
import 'core-js/es/array/flat-map';
import 'core-js/es/object/from-entries';
import 'core-js/es/object/has-own';
import 'core-js/es/promise/finally';
import 'core-js/es/string/trim-end';
import 'core-js/es/string/trim-start';
import 'core-js/es/symbol/description';
import 'core-js/web/url';
