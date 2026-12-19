export type Role = "engineer" | "reviewer";
export type Entry = {
  id: string;
  requirement: string;
  version: number;
  provider: string;
  state: string;
  createdAt: string;
  lastEvent: string;
  retries: number;
  rollbacks: number;
};
export type Index = { provider: string; workflows: Entry[] };
export type Task = {
  stage: string;
  state: string;
  attempt: number;
  requires: string[];
  output: string | null;
  instruction: string | null;
  reusedFrom: number | null;
  retryAt: string | null;
};
export type Review = {
  id: string;
  version: number;
  stage: string;
  status: string;
  reviewer: string | null;
  reason: string | null;
  digest: string;
  expiresAt: string;
  policyVersion: string;
  decidedAt: string | null;
};
type Plan = {
  version: number;
  kind: string;
  reason: string;
  actor: string;
  requirement: string;
  answer: string | null;
  sourceVersion: number | null;
  createdAt: string;
};
type Decision = {
  sequence: number;
  version: number;
  action: string;
  stage: string | null;
  attempt: number;
  at: string;
};
export type Snapshot = {
  workflow: Pick<
    Entry,
    "id" | "requirement" | "version" | "provider" | "state"
  > & {
    tasks: Task[];
    history: Decision[];
    answer: string | null;
  };
  approvals: Review[];
  plans: Plan[];
  reviewCurrent: boolean;
};
export const root = "/workflows";
export const label = (s: string) =>
  s
    .toLowerCase()
    .replaceAll("_", " ")
    .replace(/^./, (c) => c.toUpperCase());
export const date = (s: string) =>
  new Date(s).toLocaleString(undefined, {
    month: "short",
    day: "numeric",
    hour: "2-digit",
    minute: "2-digit",
    second: "2-digit",
  });
export const mode = (p: string) => (p.startsWith("replay:") ? "Replay" : p);
export function connect(role: Role, password: string) {
  const auth =
    "Basic " +
    btoa(
      String.fromCharCode(...new TextEncoder().encode(role + ":" + password)),
    );
  return async function request<T>(
    path: string,
    body?: unknown,
    signal?: AbortSignal,
  ): Promise<T> {
    const response = await fetch("/api/v1" + path, {
      method: body === undefined ? "GET" : "POST",
      signal,
      credentials: "omit",
      cache: "no-store",
      headers: {
        Authorization: auth,
        "Content-Type": "application/json",
        "X-Workflow-Request": "1",
        "X-Requested-With": "XMLHttpRequest",
      },
      body: JSON.stringify(body),
    });
    if (!response.ok) {
      const errors: Record<number, string> = {
        401: "Sign-in failed. Check the account and password.",
        403: "This account cannot perform that action.",
        409: "The review or plan changed, or its revision limit was reached. Refresh and inspect the current plan.",
        400: "Check your input and try again.",
      };
      throw new Error(
        errors[response.status] ||
          "Orchestrator unavailable (HTTP " + response.status + ").",
      );
    }
    return response.json();
  };
}
export type Session = { role: Role; request: ReturnType<typeof connect> };
