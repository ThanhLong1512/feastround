import { defineConfig } from 'orval';

// One entry per spec in api/openapi. The output is generated on every install and build, never committed:
// the spec is the only source, so the client cannot drift from it.
export default defineConfig({
  restaurant: {
    input: {
      target: '../../api/openapi/restaurant.yaml',
      // Only the shared definitions may be referenced from another file.
      parserOptions: { externalRefs: { allow: ['common.yaml'] } },
    },
    output: {
      mode: 'tags-split',
      target: 'src/generated/endpoints',
      schemas: 'src/generated/model',
      client: 'react-query',
      httpClient: 'fetch',
      clean: true,
      override: {
        mutator: {
          path: 'src/fetcher.ts',
          name: 'apiFetch',
        },
      },
    },
  },
});
