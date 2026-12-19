import { useEffect, useState, type FormEvent } from "react";
import { createRoot } from "react-dom/client";
import {
  Activity,
  ArrowRight,
  CheckCheck,
  ChevronRight,
  GitBranch,
  GitPullRequest,
  Inbox,
  LogOut,
  Plus,
  RefreshCw,
  Search,
  ShieldCheck,
  Workflow,
} from "lucide-react";
import "@fontsource-variable/inter";
import {
  connect,
  date,
  label,
  mode,
  root,
  type Index,
  type Role,
  type Session,
  type Snapshot,
} from "./api";
import { Run } from "./Run";
import "./style.css";

function Brand() {
  return (
    <div className="brand">
      <i>
        <GitBranch size={23} />
      </i>
      Relay <span>SDLC</span>
    </div>
  );
}

function Login({ enter }: { enter: (s: Session, index: Index) => void }) {
  const [role, setRole] = useState<Role>("engineer");
  const [error, setError] = useState("");
  const [busy, setBusy] = useState(false);
  async function submit(e: FormEvent<HTMLFormElement>) {
    e.preventDefault();
    const request = connect(
      role,
      String(new FormData(e.currentTarget).get("password")),
    );
    setBusy(true);
    try {
      enter({ role, request }, await request<Index>(root));
    } catch (e) {
      setError((e as Error).message);
      setBusy(false);
    }
  }
  return (
    <main className="login">
      <div className="intro">
        <Brand />
        <div>
          <div className="eyebrow">Engineering workspace</div>
          <h1>
            Follow the work.
            <br />
            <em>Review the decisions.</em>
          </h1>
          <p>
            Trace requirements through parallel tasks, plan revisions and human
            review.
          </p>
          <div className="diagram" aria-hidden="true">
            <svg viewBox="0 0 460 178">
              <path d="M35 89 H90 C145 89 110 28 173 28 H270 C333 28 298 89 353 89 H426 M35 89 H426 M90 89 C145 89 110 150 173 150 H270 C333 150 298 89 353 89" />
            </svg>
            <i>
              <GitPullRequest />
            </i>
            <i>
              <ShieldCheck />
            </i>
            <span>Implementation</span>
            <span>Testing</span>
            <span>Documentation</span>
          </div>
        </div>
        <small>Agentic SDLC platform &nbsp; / &nbsp; Local workspace</small>
      </div>
      <section>
        <form onSubmit={submit}>
          <div className="eyebrow">Workspace access</div>
          <h2>Sign in to Relay</h2>
          <p>Choose your assigned role.</p>
          <div className="switch">
            {(["engineer", "reviewer"] as const).map((r) => (
              <button
                type="button"
                key={r}
                disabled={busy}
                aria-pressed={role === r}
                onClick={() => setRole(r)}
              >
                {label(r)}
              </button>
            ))}
          </div>
          <label>
            Password
            <input
              key={role}
              name="password"
              type="password"
              required
              autoComplete="current-password"
              placeholder="Enter your password"
            />
          </label>
          {error && <p role="alert">{error}</p>}
          <button className="primary" disabled={busy}>
            {busy ? "Connecting…" : "Sign in"} <ArrowRight size={17} />
          </button>
          <small>
            Use the credentials configured for your local orchestrator.
          </small>
        </form>
      </section>
    </main>
  );
}

function Workspace({
  session,
  initial,
  exit,
}: {
  session: Session;
  initial: Index;
  exit: () => void;
}) {
  const [index, setIndex] = useState(initial);
  const [id, setId] = useState(initial.workflows[0]?.id || "");
  const [data, setData] = useState<Snapshot>();
  const [search, setSearch] = useState("");
  const [inbox, setInbox] = useState(false);
  const [creating, setCreating] = useState(false);
  const [error, setError] = useState("");
  const [offline, setOffline] = useState("");
  const [busy, setBusy] = useState(false);
  const [tick, refresh] = useState(0);
  const engineer = session.role === "engineer";
  useEffect(() => {
    const controller = new AbortController();
    const signal = controller.signal;
    let timer: number;
    async function poll() {
      try {
        const [list, snapshot] = await Promise.all([
          session.request<Index>(root, undefined, signal),
          id
            ? session.request<Snapshot>(
                root + "/" + id + "/snapshot",
                undefined,
                signal,
              )
            : undefined,
        ]);
        if (signal.aborted) return;
        setIndex(list);
        setData(snapshot);
        setOffline("");
        if (!id && list.workflows.length && !inbox) setId(list.workflows[0].id);
      } catch (e) {
        if (!signal.aborted) setOffline((e as Error).message);
      } finally {
        if (!signal.aborted) timer = window.setTimeout(poll, 2500);
      }
    }
    poll();
    return () => {
      controller.abort();
      window.clearTimeout(timer);
    };
  }, [id, tick, session, inbox]);
  const flows = index.workflows;
  const waiting = flows.filter((w) => w.state === "WAITING_FOR_APPROVAL");
  const visible = (inbox ? waiting : flows).filter((w) =>
    (w.requirement + " " + w.id).toLowerCase().includes(search.toLowerCase()),
  );
  function select(next: string) {
    setId(next);
    setError("");
    setCreating(false);
  }
  async function act(path: string, body: unknown) {
    if (busy || offline) return false;
    setBusy(true);
    setError("");
    try {
      const result = await session.request<{ id: string }>(path, body);
      if (path === root) {
        setSearch("");
        setInbox(false);
        select(result.id);
      }
      refresh((n) => n + 1);
      return true;
    } catch (e) {
      setError((e as Error).message);
      refresh((n) => n + 1);
      return false;
    } finally {
      setBusy(false);
    }
  }
  const canWrite = !busy && !offline;
  const closed = flows.filter((w) =>
    ["DRAFT_APPROVED", "SAFE_STOPPED", "FAILED"].includes(w.state),
  );
  const approved = closed.filter((w) => w.state === "DRAFT_APPROVED").length;
  const duration = closed.reduce(
    (s, w) => s + Date.parse(w.lastEvent) - Date.parse(w.createdAt),
    0,
  );
  const metrics = [
    ["Workflows", flows.length, Workflow],
    ["Awaiting review", waiting.length, Inbox],
    [
      "Draft approval rate",
      closed.length ? Math.round((100 * approved) / closed.length) + "%" : "—",
      CheckCheck,
    ],
    ["Retries", flows.reduce((n, w) => n + w.retries, 0), RefreshCw],
    ["Rollbacks", flows.reduce((n, w) => n + w.rollbacks, 0), GitPullRequest],
    [
      "Mean time to close",
      closed.length ? Math.round(duration / closed.length / 1000) + "s" : "—",
      Activity,
    ],
  ] as const;
  return (
    <>
      <header>
        <Brand />
        <span className="divider" />{" "}
        <span className="heading">Workflow console</span>
        <div className="spacer" />
        <span className="connection">
          <i className={offline ? "down" : ""} />
          {offline ? "Disconnected" : "Connected"}
        </span>
        <span className="account">{label(session.role)}</span>
        <button
          className="logout"
          onClick={exit}
          title="Sign out"
          aria-label="Sign out"
        >
          <LogOut size={17} />
        </button>
      </header>
      <main className="workspace">
        <div className="stats">
          {metrics.map(([name, value, Icon]) => (
            <div key={name}>
              <span>
                <Icon size={15} />
                {name}
              </span>
              <strong>{value}</strong>
            </div>
          ))}
        </div>
        <small className="caption">
          All workflows · Approval rate and mean duration apply to closed runs,
          including review time.
        </small>
        {(offline || error) && (
          <p role="alert">
            {offline || error}{" "}
            <button
              onClick={() => {
                setError("");
                refresh((n) => n + 1);
              }}
            >
              Refresh
            </button>
          </p>
        )}
        <div className="layout">
          <aside className="panel">
            {engineer && (
              <button
                className="primary"
                disabled={!canWrite}
                onClick={() => {
                  setError("");
                  setCreating(true);
                }}
              >
                <Plus size={17} /> New workflow
              </button>
            )}
            <div className="switch">
              {["All runs", "Inbox"].map((name, i) => (
                <button
                  key={name}
                  aria-pressed={inbox === !!i}
                  onClick={() => {
                    setInbox(!!i);
                    setSearch("");
                    select((i ? waiting : flows)[0]?.id || "");
                  }}
                >
                  {name} {i ? waiting.length : flows.length}
                </button>
              ))}
            </div>
            <label className="search">
              <Search size={16} />
              <input
                aria-label="Search workflows"
                placeholder="Search workflows"
                value={search}
                onChange={(e) => setSearch(e.target.value)}
              />
            </label>
            <div className="runs">
              {visible.map((w) => (
                <button
                  className="run"
                  key={w.id}
                  aria-pressed={id === w.id && !creating}
                  onClick={() => select(w.id)}
                >
                  <small>
                    {w.id.slice(0, 8)} · v{w.version}
                    <ChevronRight size={14} />
                  </small>
                  <strong>{w.requirement}</strong>
                  <span className={"badge " + w.state}>{label(w.state)}</span>
                  <small>{date(w.createdAt)}</small>
                </button>
              ))}
              {!visible.length && (
                <p>
                  {search
                    ? "No matches"
                    : inbox
                      ? "No pending reviews"
                      : "No workflows yet"}
                </p>
              )}
            </div>
          </aside>
          {creating ? (
            <form
              className="panel compose"
              onSubmit={(e) => {
                e.preventDefault();
                act(root, {
                  requirement: new FormData(e.currentTarget).get("requirement"),
                });
              }}
            >
              <div className="eyebrow">
                {mode(index.provider)} · New workflow
              </div>
              <h2>What should change?</h2>
              <label>
                Requirement
                <textarea
                  name="requirement"
                  required
                  maxLength={4000}
                  rows={7}
                  placeholder="Describe the desired behavior and acceptance criteria."
                />
              </label>
              <p>
                {index.provider.startsWith("replay:")
                  ? "Replay uses local example drafts. No model calls or code changes."
                  : "Live inference sends workflow context to the configured provider and may incur charges."}
              </p>
              <div className="buttons">
                <button className="primary" disabled={!canWrite}>
                  Start workflow
                </button>
                <button type="button" onClick={() => setCreating(false)}>
                  Cancel
                </button>
              </div>
            </form>
          ) : data && data.workflow.id === id ? (
            <Run
              key={id + ":" + data.workflow.version}
              data={data}
              engineer={engineer}
              enabled={canWrite}
              act={act}
              request={session.request}
            />
          ) : (
            <div className="panel empty">
              <Workflow size={38} />
              <h2>
                {id
                  ? "Loading workflow…"
                  : inbox
                    ? "Select a review"
                    : "Your workspace is ready"}
              </h2>
              <p>
                {id
                  ? ""
                  : engineer
                    ? "Create a workflow to inspect its execution graph."
                    : "Select a workflow to inspect its review history."}
              </p>
            </div>
          )}
        </div>
      </main>
    </>
  );
}

function App() {
  const [auth, setAuth] = useState<{ session: Session; initial: Index }>();
  return auth ? (
    <Workspace {...auth} exit={() => setAuth(undefined)} />
  ) : (
    <Login enter={(session, initial) => setAuth({ session, initial })} />
  );
}
createRoot(document.getElementById("root")!).render(<App />);
