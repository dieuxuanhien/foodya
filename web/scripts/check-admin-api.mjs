import { readdir, readFile } from 'node:fs/promises';
import ts from 'typescript';

// Compare method + route against Spring's live schema. Parameter names may differ on either side.
const url =
  process.argv[2] || new URL('/v3/api-docs', process.env.FOODYA_DEV_API_TARGET || 'http://localhost:8080');
const response = await fetch(url);
if (!response.ok) throw new Error(`OpenAPI returned HTTP ${response.status}`);
const spec = await response.json();
const verbs = new Set(['get', 'post', 'put', 'patch', 'delete']);
const normalize = (verb, path) => verb.toUpperCase() + ' ' + path.replace(/\$?\{[^}]+\}/g, '{}');
const backend = new Set();
const retired = new Set();
for (const [path, operations] of Object.entries(spec.paths)) {
  if (!path.startsWith('/api/v1/admin/')) continue;
  for (const [method, operation] of Object.entries(operations)) {
    if (!verbs.has(method)) continue;
    (operation.deprecated ? retired : backend).add(normalize(method, path.slice('/api/v1'.length)));
  }
}

const client = new Set();
function collect(node) {
  if (ts.isCallExpression(node) && ts.isPropertyAccessExpression(node.expression)) {
    const { expression, name } = node.expression;
    const arg = node.arguments[0];
    if (ts.isIdentifier(expression) && expression.text === 'api' && verbs.has(name.text) && arg) {
      const path = ts.isStringLiteralLike(arg)
        ? arg.text
        : ts.isTemplateExpression(arg)
          ? arg.head.text + arg.templateSpans.map((s) => '{}' + s.literal.text).join('')
          : '';
      if (path.startsWith('/admin/')) client.add(normalize(name.text, path));
    }
  }
  ts.forEachChild(node, collect);
}
for (const file of await readdir('src/api')) {
  if (!file.endsWith('.ts')) continue;
  const source = await readFile('src/api/' + file, 'utf8');
  collect(ts.createSourceFile(file, source, ts.ScriptTarget.Latest));
}
if (!backend.size || !client.size) throw new Error('No admin operations were detected');
console.log(
  `Admin operations · ${backend.size} active · ${retired.size} deprecated · ${client.size} in the web API client`,
);
for (const [a, b, message] of [
  [backend, client, 'Missing web call'],
  [client, backend, 'Unknown or retired API'],
]) {
  for (const route of a) {
    if (!b.has(route)) {
      console.error(message, route);
      process.exitCode = 1;
    }
  }
}
