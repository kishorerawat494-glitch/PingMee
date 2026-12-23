import fs from 'node:fs';
import path from 'node:path';

const resDir = path.resolve(import.meta.dirname, '..', 'app', 'src', 'main', 'res');

const EXPECTED_LOCALES = [
  'values',
  'values-ar',
  'values-de',
  'values-es',
  'values-fr',
  'values-hi',
  'values-in',
  'values-it',
  'values-ja',
  'values-ko',
  'values-pt',
  'values-ru',
  'values-ta',
];

const VALID_PLURAL_QUANTITIES = new Set(['zero', 'one', 'two', 'few', 'many', 'other']);

// Android CLDR plural quantity requirements per values directory
const PLURAL_QUANTITIES_BY_LOCALE = {
  values: { required: ['one', 'other'], allowed: ['one', 'other'] },
  'values-ar': { required: ['zero', 'one', 'two', 'few', 'many', 'other'], allowed: ['zero', 'one', 'two', 'few', 'many', 'other'] },
  'values-de': { required: ['one', 'other'], allowed: ['one', 'other'] },
  'values-es': { required: ['one', 'other'], allowed: ['one', 'many', 'other'] },
  'values-fr': { required: ['one', 'other'], allowed: ['one', 'many', 'other'] },
  'values-hi': { required: ['one', 'other'], allowed: ['one', 'other'] },
  'values-in': { required: ['other'], allowed: ['other'] },
  'values-it': { required: ['one', 'other'], allowed: ['one', 'many', 'other'] },
  'values-ja': { required: ['other'], allowed: ['other'] },
  'values-ko': { required: ['other'], allowed: ['other'] },
  'values-pt': { required: ['one', 'other'], allowed: ['one', 'many', 'other'] },
  'values-ru': { required: ['one', 'few', 'many', 'other'], allowed: ['one', 'few', 'many', 'other'] },
  'values-ta': { required: ['one', 'other'], allowed: ['one', 'other'] },
};

// Detect double-encoded UTF-8 mojibake (UTF-8 bytes decoded as Windows-1252 and re-saved as UTF-8).
const MOJIBAKE_REGEX =
  /Ã[\u0080-\u00BF]|Ã„|Ã–|Ãœ|ÃŸ|â€|â„|Â[·©®°±×÷»«\u00A0]|à¤|à¥|à®|Ø[\u00A1-\u00BF]|Ù[\u0080-\u009F\u201A-\u203A\u0152\u0153\u0160\u0161\u0178\u017D\u017E\u0192\u02C6\u02DC\u20AC]|Ð[\u0090-\u00BF]|Ñ[\u0080-\u008F\u201A-\u203A\u0152\u0153\u0160\u0161\u0178\u017D\u017E\u0192\u02C6\u02DC\u20AC]|ã[\u0080-\u0083]/;

function checkUnicodeValidity(text, label) {
  const errors = [];
  if (label.startsWith('values-')) {
    const m = MOJIBAKE_REGEX.exec(text);
    if (m) {
      errors.push(`${label}: contains suspected UTF-8 mojibake sequence "${m[0]}"`);
    }
  }
  for (let i = 0; i < text.length; i++) {
    const code = text.charCodeAt(i);
    if (code === 0xfffd) {
      errors.push(`${label}: contains Unicode replacement character U+FFFD`);
      break;
    }
    if (
      (code >= 0x0000 && code <= 0x0008) ||
      code === 0x000b ||
      code === 0x000c ||
      (code >= 0x000e && code <= 0x001f) ||
      code === 0xfffe ||
      code === 0xffff
    ) {
      errors.push(`${label}: contains illegal XML/Unicode control character U+${code.toString(16).toUpperCase().padStart(4, '0')}`);
      break;
    }
    if (code >= 0xd800 && code <= 0xdbff) {
      const next = text.charCodeAt(i + 1);
      if (!(next >= 0xdc00 && next <= 0xdfff)) {
        errors.push(`${label}: contains lone high surrogate at index ${i}`);
        break;
      }
      i++;
    } else if (code >= 0xdc00 && code <= 0xdfff) {
      errors.push(`${label}: contains lone low surrogate at index ${i}`);
      break;
    }
  }
  return errors;
}

function parseAttributes(attrString) {
  const attrs = {};
  const attrRegex = /([a-zA-Z_:][\w:.-]*)\s*=\s*(?:"([^"]*)"|'([^']*)')/g;
  let match;
  let consumed = '';
  while ((match = attrRegex.exec(attrString)) !== null) {
    attrs[match[1]] = match[2] ?? match[3] ?? '';
    consumed += match[0];
  }
  const leftover = attrString.replace(attrRegex, '').trim();
  return { attrs, hasInvalidSyntax: leftover.length > 0 };
}

function stripCommentsAndHeader(xmlContent, label) {
  const errors = [];
  let stripped = xmlContent.replace(/^\uFEFF/, '');
  stripped = stripped.replace(/^<\?xml\s+[^?]*\?>\s*/i, '');

  // Check comments for '--' inside body or unclosed comment
  let idx = 0;
  let out = '';
  while (idx < stripped.length) {
    const start = stripped.indexOf('<!--', idx);
    if (start === -1) {
      out += stripped.slice(idx);
      break;
    }
    out += stripped.slice(idx, start);
    const end = stripped.indexOf('-->', start + 4);
    if (end === -1) {
      errors.push(`${label}: unclosed XML comment`);
      out += stripped.slice(start + 4);
      break;
    }
    const commentBody = stripped.slice(start + 4, end);
    if (commentBody.includes('--')) {
      errors.push(`${label}: XML comment contains invalid '--' sequence`);
    }
    idx = end + 3;
  }
  return { body: out, errors };
}

function validateValueEscaping(rawValue, label) {
  const errors = [];

  // Strip valid outer quotes for Android double-quoted string literals
  const isDoubleQuoted = rawValue.length >= 2 && rawValue.startsWith('"') && rawValue.endsWith('"');
  const inner = isDoubleQuoted ? rawValue.slice(1, -1) : rawValue;

  // 1. Unescaped XML '&'
  const badAmp = /&(?!(?:amp|lt|gt|apos|quot|#\d+|#x[0-9a-fA-F]+);)/;
  if (badAmp.test(rawValue)) {
    errors.push(`${label}: unescaped '&' in "${rawValue}"`);
  }

  // 2. Unescaped raw '<' or '>' inside value text
  if (/[<>]/.test(rawValue)) {
    errors.push(`${label}: unescaped '<' or '>' in "${rawValue}"`);
  }

  // 3. Apostrophe escaping: unescaped ASCII apostrophe outside double quotes
  if (!isDoubleQuoted) {
    for (let i = 0; i < inner.length; i++) {
      if (inner[i] === "'") {
        let backslashes = 0;
        for (let j = i - 1; j >= 0 && inner[j] === '\\'; j--) backslashes++;
        if (backslashes % 2 === 0) {
          errors.push(`${label}: unescaped ASCII apostrophe (') in "${rawValue}" (use \\' or ’)`);
          break;
        }
      }
    }
  }

  // 4. Unescaped double quote inside string value
  for (let i = 0; i < inner.length; i++) {
    if (inner[i] === '"') {
      let backslashes = 0;
      for (let j = i - 1; j >= 0 && inner[j] === '\\'; j--) backslashes++;
      if (backslashes % 2 === 0) {
        errors.push(`${label}: unescaped double quote (") in "${rawValue}" (use \\" or &quot;)`);
        break;
      }
    }
  }

  // 5. Backslash escapes
  for (let i = 0; i < inner.length; i++) {
    if (inner[i] === '\\') {
      if (i + 1 >= inner.length) {
        errors.push(`${label}: trailing unescaped backslash in "${rawValue}"`);
        break;
      }
      const next = inner[i + 1];
      if (!['n', 't', "'", '"', '\\', '?', '@', 'u'].includes(next)) {
        errors.push(`${label}: invalid backslash escape "\\${next}" in "${rawValue}"`);
        break;
      }
      if (next === 'u') {
        const hex = inner.slice(i + 2, i + 6);
        if (!/^[0-9a-fA-F]{4}$/.test(hex)) {
          errors.push(`${label}: invalid unicode escape "\\u${hex}" in "${rawValue}"`);
          break;
        }
        i += 5;
      } else {
        i += 1;
      }
    }
  }

  return errors;
}

const FORMAT_SPECIFIER_REGEX =
  /%(?:(\d+)\$)?[-#+ 0,(]*(?:\d+)?(?:\.\d+)?([bBhHsScCdoxXeEfgGaA]|t[HIklMSLNpzZsQBbhAaCYyjmdeRTrDFc])|%([%n])/g;

function extractFormatSignature(str, label) {
  const errors = [];
  const specs = [];
  let unnumberedCount = 0;
  let numberedCount = 0;
  let seqIndex = 1;
  const argTypes = new Map();
  const masked = [];

  let match;
  FORMAT_SPECIFIER_REGEX.lastIndex = 0;
  while ((match = FORMAT_SPECIFIER_REGEX.exec(str)) !== null) {
    masked.push([match.index, match.index + match[0].length]);
    if (match[3]) {
      // %% or %n
      continue;
    }
    const posStr = match[1];
    const conv = match[2];
    let index;
    if (posStr !== undefined) {
      index = Number.parseInt(posStr, 10);
      if (index <= 0) {
        errors.push(`${label}: invalid format argument index %${posStr}$${conv}`);
        continue;
      }
      numberedCount++;
    } else {
      index = seqIndex++;
      unnumberedCount++;
    }
    specs.push({ index, conv, raw: match[0] });
    if (argTypes.has(index) && argTypes.get(index) !== conv) {
      errors.push(
        `${label}: conflicting types for format argument #${index} (${argTypes.get(index)} vs ${conv})`,
      );
    } else {
      argTypes.set(index, conv);
    }
  }

  // Check for stray '%' outside matched specifiers
  if (specs.length > 0 || /%/.test(str)) {
    for (let i = 0; i < str.length; i++) {
      if (str[i] === '%') {
        const covered = masked.some(([start, end]) => i >= start && i < end);
        if (!covered) {
          errors.push(`${label}: malformed or unescaped '%' at offset ${i} in "${str}"`);
          break;
        }
      }
    }
  }

  if (specs.length > 1 && unnumberedCount > 0) {
    errors.push(
      `${label}: multiple format specifiers must use explicit positional arguments (%1$s, %2$d) in "${str}"`,
    );
  }
  if (numberedCount > 0 && unnumberedCount > 0) {
    errors.push(`${label}: mixed positional and non-positional format specifiers in "${str}"`);
  }

  // Verify indices are contiguous 1..N
  const indices = [...argTypes.keys()].sort((a, b) => a - b);
  for (let i = 0; i < indices.length; i++) {
    if (indices[i] !== i + 1) {
      errors.push(`${label}: non-contiguous format argument indices ${JSON.stringify(indices)} in "${str}"`);
      break;
    }
  }

  const signature = indices.map((idx) => `${idx}:${argTypes.get(idx)}`);
  return { count: indices.length, signature, errors };
}

function parseResourceFile(filePath, locale, fileName) {
  const label = `${locale}/${fileName}`;
  const rawXml = fs.readFileSync(filePath, 'utf8');
  const errors = [];

  errors.push(...checkUnicodeValidity(rawXml, label));
  const { body, errors: commentErrors } = stripCommentsAndHeader(rawXml, label);
  errors.push(...commentErrors);

  const rootMatch = body.match(/^\s*<resources\b([^>]*)>([\s\S]*)<\/resources>\s*$/);
  if (!rootMatch) {
    errors.push(`${label}: missing or malformed <resources>...</resources> root element`);
    return { entries: [], errors };
  }
  const rootAttrs = parseAttributes(rootMatch[1]);
  if (rootAttrs.hasInvalidSyntax) {
    errors.push(`${label}: malformed attributes on <resources>`);
  }

  const content = rootMatch[2];
  const entries = [];

  // Tokenize top-level elements inside <resources>
  const elementRegex = /<(string|plurals|string-array)\b([^>]*)>([\s\S]*?)<\/\1>/g;
  let lastIndex = 0;
  let m;
  while ((m = elementRegex.exec(content)) !== null) {
    const gap = content.slice(lastIndex, m.index).trim();
    if (gap.length > 0) {
      errors.push(`${label}: unexpected content or malformed XML between elements: "${gap.slice(0, 60)}"`);
    }
    lastIndex = m.index + m[0].length;

    const [, type, attrRaw, innerXml] = m;
    const { attrs, hasInvalidSyntax } = parseAttributes(attrRaw);
    if (hasInvalidSyntax || !attrs.name) {
      errors.push(`${label}: <${type}> missing valid name attribute (attrs: "${attrRaw.trim()}")`);
      continue;
    }
    const name = attrs.name;
    const translatableAttr = attrs.translatable;
    if (translatableAttr !== undefined && translatableAttr !== 'true' && translatableAttr !== 'false') {
      errors.push(`${label} [${name}]: invalid translatable="${translatableAttr}"`);
    }
    const translatable = translatableAttr !== 'false';
    const itemLabel = `${label} [${type}:${name}]`;

    if (type === 'string') {
      errors.push(...validateValueEscaping(innerXml, itemLabel));
      const fmt = extractFormatSignature(innerXml, itemLabel);
      errors.push(...fmt.errors);
      entries.push({ type, name, translatable, value: innerXml, signature: fmt.signature, argCount: fmt.count, file: fileName });
    } else if (type === 'plurals') {
      const items = new Map();
      const itemRegex = /<item\b([^>]*)>([\s\S]*?)<\/item>/g;
      let itemLast = 0;
      let im;
      while ((im = itemRegex.exec(innerXml)) !== null) {
        const itemGap = innerXml.slice(itemLast, im.index).trim();
        if (itemGap.length > 0) {
          errors.push(`${itemLabel}: unexpected content inside <plurals>: "${itemGap.slice(0, 60)}"`);
        }
        itemLast = im.index + im[0].length;
        const itemParsed = parseAttributes(im[1]);
        const qty = itemParsed.attrs.quantity;
        if (itemParsed.hasInvalidSyntax || !qty || !VALID_PLURAL_QUANTITIES.has(qty)) {
          errors.push(`${itemLabel}: invalid plural item quantity "${qty ?? ''}"`);
          continue;
        }
        if (items.has(qty)) {
          errors.push(`${itemLabel}: duplicate plural quantity "${qty}"`);
          continue;
        }
        const val = im[2];
        const qtyLabel = `${itemLabel}[${qty}]`;
        errors.push(...validateValueEscaping(val, qtyLabel));
        const fmt = extractFormatSignature(val, qtyLabel);
        errors.push(...fmt.errors);
        items.set(qty, { value: val, signature: fmt.signature, argCount: fmt.count });
      }
      const trailingItemGap = innerXml.slice(itemLast).trim();
      if (trailingItemGap.length > 0) {
        errors.push(`${itemLabel}: trailing malformed XML inside <plurals>: "${trailingItemGap.slice(0, 60)}"`);
      }
      entries.push({ type, name, translatable, items, file: fileName });
    } else if (type === 'string-array') {
      const items = [];
      const itemRegex = /<item\b([^>]*)>([\s\S]*?)<\/item>/g;
      let itemLast = 0;
      let im;
      while ((im = itemRegex.exec(innerXml)) !== null) {
        const itemGap = innerXml.slice(itemLast, im.index).trim();
        if (itemGap.length > 0) {
          errors.push(`${itemLabel}: unexpected content inside <string-array>: "${itemGap.slice(0, 60)}"`);
        }
        itemLast = im.index + im[0].length;
        const val = im[2];
        const idxLabel = `${itemLabel}[${items.length}]`;
        errors.push(...validateValueEscaping(val, idxLabel));
        const fmt = extractFormatSignature(val, idxLabel);
        errors.push(...fmt.errors);
        items.push({ value: val, signature: fmt.signature, argCount: fmt.count });
      }
      const trailingItemGap = innerXml.slice(itemLast).trim();
      if (trailingItemGap.length > 0) {
        errors.push(`${itemLabel}: trailing malformed XML inside <string-array>: "${trailingItemGap.slice(0, 60)}"`);
      }
      entries.push({ type, name, translatable, items, file: fileName });
    }
  }
  const trailingGap = content.slice(lastIndex).trim();
  if (trailingGap.length > 0) {
    errors.push(`${label}: unexpected trailing content or malformed XML: "${trailingGap.slice(0, 60)}"`);
  }

  return { entries, errors };
}

function collectLocaleResources(localeDirName) {
  const dirPath = path.join(resDir, localeDirName);
  const files = fs
    .readdirSync(dirPath, { withFileTypes: true })
    .filter((d) => d.isFile() && d.name.endsWith('.xml') && d.name !== 'themes.xml')
    .map((d) => d.name)
    .sort();

  const errors = [];
  const byTypeAndName = {
    string: new Map(),
    plurals: new Map(),
    'string-array': new Map(),
  };
  const allNames = new Map();

  for (const fileName of files) {
    const parsed = parseResourceFile(path.join(dirPath, fileName), localeDirName, fileName);
    errors.push(...parsed.errors);
    for (const entry of parsed.entries) {
      const typeMap = byTypeAndName[entry.type];
      if (typeMap.has(entry.name)) {
        const prev = typeMap.get(entry.name);
        errors.push(
          `${localeDirName}: duplicate <${entry.type}> "${entry.name}" in ${prev.file} and ${entry.file}`,
        );
      } else {
        typeMap.set(entry.name, entry);
      }

      if (allNames.has(entry.name) && allNames.get(entry.name).type !== entry.type) {
        const prev = allNames.get(entry.name);
        errors.push(
          `${localeDirName}: resource name "${entry.name}" reused across types (<${prev.type}> in ${prev.file} and <${entry.type}> in ${entry.file})`,
        );
      } else if (!allNames.has(entry.name)) {
        allNames.set(entry.name, entry);
      }
    }
  }

  return { files, byTypeAndName, errors };
}

function validate() {
  const actualLocaleDirs = fs
    .readdirSync(resDir, { withFileTypes: true })
    .filter((d) => d.isDirectory() && (d.name === 'values' || d.name.startsWith('values-')) && d.name !== 'values-night')
    .map((d) => d.name)
    .sort();

  const missingLocales = EXPECTED_LOCALES.filter((d) => !actualLocaleDirs.includes(d));
  const extraLocales = actualLocaleDirs.filter((d) => !EXPECTED_LOCALES.includes(d));

  let hasErrors = false;
  if (missingLocales.length > 0) {
    console.error(`[FAIL] Missing expected locale directories: ${missingLocales.join(', ')}`);
    hasErrors = true;
  }
  if (extraLocales.length > 0) {
    console.error(`[FAIL] Unexpected values* directories: ${extraLocales.join(', ')}`);
    hasErrors = true;
  }

  const base = collectLocaleResources('values');
  const basePluralCfg = PLURAL_QUANTITIES_BY_LOCALE.values;

  const baseTranslatableStrings = new Map();
  const baseTranslatablePlurals = new Map();
  const baseTranslatableArrays = new Map();
  const nonTranslatableKeys = new Map();

  for (const [name, entry] of base.byTypeAndName.string.entries()) {
    if (!entry.translatable) {
      nonTranslatableKeys.set(`string:${name}`, entry);
      continue;
    }
    if (entry.value.trim().length === 0) {
      base.errors.push(`values/${entry.file} [string:${name}]: empty base string`);
    }
    baseTranslatableStrings.set(name, entry);
  }
  for (const [name, entry] of base.byTypeAndName.plurals.entries()) {
    if (!entry.translatable) {
      nonTranslatableKeys.set(`plurals:${name}`, entry);
      continue;
    }
    for (const reqQty of basePluralCfg.required) {
      if (!entry.items.has(reqQty)) {
        base.errors.push(`values/${entry.file} [plurals:${name}]: missing required quantity "${reqQty}"`);
      }
    }
    for (const [qty, item] of entry.items.entries()) {
      if (!basePluralCfg.allowed.includes(qty)) {
        base.errors.push(`values/${entry.file} [plurals:${name}]: invalid quantity "${qty}" for base locale`);
      }
      if (item.value.trim().length === 0) {
        base.errors.push(`values/${entry.file} [plurals:${name}][${qty}]: empty plural item`);
      }
    }
    const baseSig = entry.items.get('other')?.signature ?? [...entry.items.values()][0]?.signature ?? [];
    for (const [qty, item] of entry.items.entries()) {
      if (JSON.stringify(item.signature) !== JSON.stringify(baseSig)) {
        base.errors.push(
          `values/${entry.file} [plurals:${name}][${qty}]: inconsistent format args ${JSON.stringify(item.signature)} vs ${JSON.stringify(baseSig)}`,
        );
      }
    }
    baseTranslatablePlurals.set(name, { ...entry, signature: baseSig, argCount: baseSig.length });
  }
  for (const [name, entry] of base.byTypeAndName['string-array'].entries()) {
    if (!entry.translatable) {
      nonTranslatableKeys.set(`string-array:${name}`, entry);
      continue;
    }
    baseTranslatableArrays.set(name, entry);
  }

  const totalTranslatableKeys =
    baseTranslatableStrings.size + baseTranslatablePlurals.size + baseTranslatableArrays.size;

  console.log(
    `Base locale (values): ${base.files.length} files, ${totalTranslatableKeys} translatable keys ` +
      `(${baseTranslatableStrings.size} strings, ${baseTranslatablePlurals.size} plurals, ${baseTranslatableArrays.size} arrays; ` +
      `${nonTranslatableKeys.size} translatable="false" excluded)`,
  );

  if (base.errors.length > 0) {
    hasErrors = true;
    console.log(`[FAIL] values: ${base.errors.length} error(s)`);
    for (const err of base.errors) console.log(`  - ${err}`);
  } else {
    console.log(`[OK] values: ${base.files.length} files, ${totalTranslatableKeys} translatable keys valid`);
  }

  const targetLocales = EXPECTED_LOCALES.filter((d) => d !== 'values' && actualLocaleDirs.includes(d));
  console.log(`Target locales (${targetLocales.length}): ${targetLocales.join(', ')}\n`);

  for (const dir of targetLocales) {
    const loc = collectLocaleResources(dir);
    const errors = [...loc.errors];
    const pluralCfg = PLURAL_QUANTITIES_BY_LOCALE[dir];

    // Check matching XML filenames
    const missingFiles = base.files.filter((f) => !loc.files.includes(f));
    const extraFiles = loc.files.filter((f) => !base.files.includes(f));
    if (missingFiles.length > 0) {
      errors.push(`Missing resource file(s): ${missingFiles.join(', ')}`);
    }
    if (extraFiles.length > 0) {
      errors.push(`Unexpected resource file(s): ${extraFiles.join(', ')}`);
    }

    // Check strings
    let validStrings = 0;
    for (const [name, baseEntry] of baseTranslatableStrings.entries()) {
      const targetEntry = loc.byTypeAndName.string.get(name);
      if (!targetEntry) {
        errors.push(`Missing string "${name}" (expected in ${baseEntry.file})`);
        continue;
      }
      if (!targetEntry.translatable) {
        errors.push(`Unexpected translatable="false" on "${name}" in ${targetEntry.file}`);
      }
      if (targetEntry.file !== baseEntry.file) {
        errors.push(`String "${name}" in ${targetEntry.file}, expected in ${baseEntry.file}`);
      }
      if (targetEntry.value.trim().length === 0) {
        errors.push(`Empty translation for string "${name}" in ${targetEntry.file}`);
      }
      if (
        targetEntry.argCount !== baseEntry.argCount ||
        JSON.stringify(targetEntry.signature) !== JSON.stringify(baseEntry.signature)
      ) {
        errors.push(
          `Format mismatch [${name}]: expected ${JSON.stringify(baseEntry.signature)}, got ${JSON.stringify(targetEntry.signature)}`,
        );
      } else {
        validStrings++;
      }
    }

    // Check unexpected strings or excluded translatable="false"
    for (const [name, targetEntry] of loc.byTypeAndName.string.entries()) {
      if (nonTranslatableKeys.has(`string:${name}`)) {
        errors.push(`Non-translatable string "${name}" (translatable="false" in values) must not appear in ${dir}/${targetEntry.file}`);
      } else if (!baseTranslatableStrings.has(name)) {
        errors.push(`Unexpected string "${name}" in ${targetEntry.file}`);
      }
    }

    // Check plurals
    let validPlurals = 0;
    for (const [name, baseEntry] of baseTranslatablePlurals.entries()) {
      const targetEntry = loc.byTypeAndName.plurals.get(name);
      if (!targetEntry) {
        errors.push(`Missing plurals "${name}" (expected in ${baseEntry.file})`);
        continue;
      }
      if (!targetEntry.translatable) {
        errors.push(`Unexpected translatable="false" on plurals "${name}" in ${targetEntry.file}`);
      }
      if (targetEntry.file !== baseEntry.file) {
        errors.push(`Plurals "${name}" in ${targetEntry.file}, expected in ${baseEntry.file}`);
      }
      let pluralOk = true;
      for (const reqQty of pluralCfg.required) {
        if (!targetEntry.items.has(reqQty)) {
          errors.push(`Plurals "${name}" in ${targetEntry.file} missing required quantity "${reqQty}"`);
          pluralOk = false;
        }
      }
      for (const [qty, item] of targetEntry.items.entries()) {
        if (!pluralCfg.allowed.includes(qty)) {
          errors.push(`Plurals "${name}" in ${targetEntry.file} has unused quantity "${qty}" for ${dir}`);
          pluralOk = false;
        }
        if (item.value.trim().length === 0) {
          errors.push(`Empty plural item [${name}][${qty}] in ${targetEntry.file}`);
          pluralOk = false;
        }
        if (
          item.argCount !== baseEntry.argCount ||
          JSON.stringify(item.signature) !== JSON.stringify(baseEntry.signature)
        ) {
          errors.push(
            `Format mismatch [${name}][${qty}]: expected ${JSON.stringify(baseEntry.signature)}, got ${JSON.stringify(item.signature)}`,
          );
          pluralOk = false;
        }
      }
      if (pluralOk) validPlurals++;
    }

    for (const [name, targetEntry] of loc.byTypeAndName.plurals.entries()) {
      if (nonTranslatableKeys.has(`plurals:${name}`)) {
        errors.push(`Non-translatable plurals "${name}" must not appear in ${dir}/${targetEntry.file}`);
      } else if (!baseTranslatablePlurals.has(name)) {
        errors.push(`Unexpected plurals "${name}" in ${targetEntry.file}`);
      }
    }

    // Check string-arrays
    let validArrays = 0;
    for (const [name, baseEntry] of baseTranslatableArrays.entries()) {
      const targetEntry = loc.byTypeAndName['string-array'].get(name);
      if (!targetEntry) {
        errors.push(`Missing string-array "${name}" (expected in ${baseEntry.file})`);
        continue;
      }
      if (targetEntry.items.length !== baseEntry.items.length) {
        errors.push(
          `string-array "${name}" length mismatch: expected ${baseEntry.items.length}, got ${targetEntry.items.length}`,
        );
        continue;
      }
      let arrayOk = true;
      for (let i = 0; i < baseEntry.items.length; i++) {
        if (JSON.stringify(targetEntry.items[i].signature) !== JSON.stringify(baseEntry.items[i].signature)) {
          errors.push(
            `Format mismatch [${name}][${i}]: expected ${JSON.stringify(baseEntry.items[i].signature)}, got ${JSON.stringify(targetEntry.items[i].signature)}`,
          );
          arrayOk = false;
        }
      }
      if (arrayOk) validArrays++;
    }

    for (const [name, targetEntry] of loc.byTypeAndName['string-array'].entries()) {
      if (nonTranslatableKeys.has(`string-array:${name}`)) {
        errors.push(`Non-translatable string-array "${name}" must not appear in ${dir}/${targetEntry.file}`);
      } else if (!baseTranslatableArrays.has(name)) {
        errors.push(`Unexpected string-array "${name}" in ${targetEntry.file}`);
      }
    }

    const totalPresent = validStrings + validPlurals + validArrays;
    if (errors.length === 0) {
      console.log(
        `[OK] ${dir}: ${loc.files.length}/${base.files.length} files, ` +
          `${validStrings}/${baseTranslatableStrings.size} strings, ` +
          `${validPlurals}/${baseTranslatablePlurals.size} plurals (${totalPresent}/${totalTranslatableKeys} total), 0 errors`,
      );
    } else {
      hasErrors = true;
      console.log(
        `[FAIL] ${dir}: ${loc.files.length}/${base.files.length} files, ` +
          `${loc.byTypeAndName.string.size}/${baseTranslatableStrings.size} strings, ` +
          `${loc.byTypeAndName.plurals.size}/${baseTranslatablePlurals.size} plurals (${errors.length} error(s))`,
      );
      for (const err of errors) {
        console.log(`  - ${err}`);
      }
    }
  }

  if (hasErrors) {
    process.exitCode = 1;
  } else {
    console.log(
      `\nAll ${EXPECTED_LOCALES.length} locales (${base.files.length} files each, ${totalTranslatableKeys} translatable keys) validated successfully with 0 errors.`,
    );
  }
}

validate();
