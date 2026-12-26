import type { Problem } from './generated/model';

let baseUrl = '';

/**
 * Where the API is: the gateway, or the web app's own server when it proxies calls. Set once at start-up;
 * empty means the same origin as the page.
 */
export function setApiBaseUrl(url: string): void {
  // A loop, not /\/+$/: that regex retries from every slash and takes quadratic time on a long run of them.
  let end = url.length;
  while (end > 0 && url[end - 1] === '/') end--;
  baseUrl = url.slice(0, end);
}

/** An error answer from the API: RFC 9457 problem details with FeastRound's stable code. */
export class ApiProblem extends Error {
  readonly status: number;
  readonly problem: Problem | undefined;

  constructor(status: number, problem: Problem | undefined) {
    super(problem?.code ? `${problem.code}: ${problem.title}` : `HTTP ${status}`);
    this.name = 'ApiProblem';
    this.status = status;
    this.problem = problem;
  }

  /** The code to show a translated message for, such as FR-COMMON-003. */
  get code(): string | undefined {
    return this.problem?.code;
  }
}

/**
 * The HTTP call behind every generated function and hook. A 2xx answer resolves with orval's response shape;
 * any other answer rejects with an ApiProblem, so TanStack Query treats it as an error.
 */
export async function apiFetch<T>(url: string, options: RequestInit): Promise<T> {
  const response = await fetch(`${baseUrl}${url}`, {
    ...options,
    headers: { Accept: 'application/json, application/problem+json', ...options.headers },
  });
  const text = await response.text();
  const body: unknown = text ? JSON.parse(text) : undefined;
  if (!response.ok) {
    throw new ApiProblem(response.status, body as Problem | undefined);
  }
  return { data: body, status: response.status, headers: response.headers } as T;
}
