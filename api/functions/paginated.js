// Spectral function for the rule fr-pages-take-page-and-size.
// Input: a path item. Every operation in it whose 200 response is a Page must accept
// the query parameters page and size, declared on the operation or on the path item.

const METHODS = ['get', 'put', 'post', 'delete', 'options', 'head', 'patch', 'trace'];

// A Page has an array named content and a page member, directly or through allOf.
function isPage(schema, depth = 0) {
  if (!schema || typeof schema !== 'object' || depth > 10) return false;
  const props = schema.properties;
  if (props && props.page && props.content) return true;
  return Array.isArray(schema.allOf) && schema.allOf.some((part) => isPage(part, depth + 1));
}

function queryNames(parameters) {
  return (Array.isArray(parameters) ? parameters : [])
    .filter((p) => p && p.in === 'query')
    .map((p) => p.name);
}

export default function paginated(pathItem, _options, context) {
  if (!pathItem || typeof pathItem !== 'object') return [];
  const shared = queryNames(pathItem.parameters);
  const results = [];
  for (const method of METHODS) {
    const operation = pathItem[method];
    const content = operation && operation.responses && operation.responses['200'] && operation.responses['200'].content;
    if (!content) continue;
    if (!Object.values(content).some((media) => media && isPage(media.schema))) continue;
    const names = new Set([...shared, ...queryNames(operation.parameters)]);
    const missing = ['page', 'size'].filter((name) => !names.has(name));
    if (missing.length > 0) {
      results.push({
        message: `${method.toUpperCase()} returns a Page, so it must accept ${missing.join(' and ')} (common.yaml#/components/parameters)`,
        path: [...context.path, method],
      });
    }
  }
  return results;
}
