import { useEffect, useState } from "react";
import {
  GitBranch,
  History,
  Layers,
  ListChecks,
  ShieldCheck,
} from "lucide-react";
import {
  date,
  label,
  mode,
  root,
  type Session,
  type Snapshot,
  type Task,
} from "./api";
import { Graph } from "./Graph";

type Props = {
  data: Snapshot;
  engineer: boolean;
  enabled: boolean;
  request: Session["request"];
  act: (path: string, body: unknown) => Promise<boolean>;
};
const tabs = [
  ["Graph", GitBranch],
  ["Plans", Layers],
  ["Reviews", ShieldCheck],
  ["Activity", History],
] as const;

export function Run(props: Props) {
  const {
    data: { workflow: w, approvals, reviewCurrent },
    engineer,
    act,
    enabled,
  } = props;
  const [tab, setTab] = useState("Graph");
  const [selected, select] = useState("");
  const url = root + "/" + w.id;
  const review = approvals.find(
    (r) => r.status === "PENDING" && r.version === w.version,
  );
  const blocked = w.tasks.find((t) => t.state === "BLOCKED");
  const focus =
    selected ||
    review?.stage ||
    blocked?.stage ||
    w.tasks.find((t) => t.state === "RUNNING")?.stage ||
    "REQUIREMENTS";
  const task = w.tasks.find((t) => t.stage === focus)!;
  const done = w.tasks.filter((t) => t.state === "SUCCEEDED").length;
  return (
    <section className="detail">
      <div className="title">
        <div className="meta">
          <b>{w.id.slice(0, 8)}</b> / Plan v{w.version}{" "}
          <span className="mode">{mode(w.provider)}</span>
          <span className={"badge " + w.state}>{label(w.state)}</span>
        </div>
        <h1>{w.requirement}</h1>
        {w.answer && <p>Clarification · {w.answer}</p>}
        <div className="meter">
          <progress value={done} max={w.tasks.length} />
          {done} of {w.tasks.length} stages
        </div>
      </div>
      {blocked && (
        <form
          className="notice"
          onSubmit={(e) => {
            e.preventDefault();
            act(url + "/clarifications", {
              answer: new FormData(e.currentTarget).get("answer"),
            });
          }}
        >
          <h3>Clarification needed</h3>
          <p>{blocked.output}</p>
          {engineer && (
            <>
              <textarea
                aria-label="Clarification"
                name="answer"
                required
                maxLength={4000}
                placeholder="Describe the expected behavior"
              />
              <button className="primary" disabled={!enabled}>
                Submit clarification
              </button>
            </>
          )}
        </form>
      )}
      {review && (
        <div className="notice">
          <div className="row">
            <ShieldCheck size={19} />
            <h3>{label(review.stage)} review</h3>
            <span className="spacer" />
            <small>Expiry · {date(review.expiresAt)}</small>
          </div>
          {reviewCurrent ? (
            engineer ? (
              <p>Waiting for a reviewer. This run is paused.</p>
            ) : (
              <form
                key={review.id}
                onSubmit={(e) => {
                  e.preventDefault();
                  const values = new FormData(e.currentTarget);
                  const action = values.get("decision");
                  if (action === "approve" || action === "reject")
                    act("/approvals/" + review.id + "/" + action, {
                      digest: review.digest,
                      reason: values.get("reason"),
                    });
                }}
              >
                <details>
                  <summary>Inspect draft and decision scope</summary>
                  <pre>
                    {w.tasks.find((t) => t.stage === review.stage)?.output}
                  </pre>
                  <small>
                    {review.policyVersion} · SHA-256 {review.digest}
                  </small>
                </details>
                <p>
                  Review the draft stages below. Approval authorizes draft work
                  only.
                </p>
                <div className="buttons">
                  <input
                    required
                    maxLength={1000}
                    aria-label="Decision reason"
                    name="reason"
                    placeholder="Decision reason"
                  />
                  <select
                    name="decision"
                    aria-label="Decision"
                    required
                    defaultValue=""
                  >
                    <option value="">Decision…</option>
                    <option value="approve">Approve</option>
                    <option value="reject">Reject</option>
                  </select>
                  <button className="primary" disabled={!enabled}>
                    Record decision
                  </button>
                </div>
              </form>
            )
          ) : (
            <>
              <p>
                Review expired or changed. The engineer must request a fresh
                review.
              </p>
              {engineer && (
                <button
                  disabled={!enabled}
                  onClick={() => act(url + "/renew", {})}
                >
                  Renew review
                </button>
              )}
            </>
          )}
        </div>
      )}
      <nav>
        {tabs.map(([name, Icon]) => (
          <button
            key={name}
            aria-pressed={tab === name}
            onClick={() => setTab(name)}
          >
            <Icon size={16} />
            {name}
          </button>
        ))}
      </nav>
      {tab === "Graph" && (
        <div className="split">
          <div className="panel graph">
            <div className="row">
              <strong>Execution graph</strong>
              <small>Choose a stage</small>
            </div>
            <Graph tasks={w.tasks} selected={focus} onSelect={select} />
          </div>
          <div className="panel inspector">
            <div className="eyebrow">
              <ListChecks size={16} /> Stage details
            </div>
            <h2>{label(task.stage)}</h2>
            <span className={"badge " + task.state}>{label(task.state)}</span>
            <dl>
              <dt>Attempt</dt>
              <dd>{task.attempt}</dd>
              {task.reusedFrom && (
                <>
                  <dt>Reused from</dt>
                  <dd>v{task.reusedFrom}</dd>
                </>
              )}
              {task.retryAt && (
                <>
                  <dt>Retry at</dt>
                  <dd>{date(task.retryAt)}</dd>
                </>
              )}
              <dt>Depends on</dt>
              <dd>{task.requires.map(label).join(", ") || "None"}</dd>
            </dl>
            {task.instruction && <p>Instruction · {task.instruction}</p>}
            <h3>Stage output</h3>
            <pre>{task.output || "No output yet."}</pre>
            <small>
              Draft evidence only. No source files are modified or released.
            </small>
            {engineer && !blocked && (
              <button onClick={() => setTab("Plans")}>Revise plan</button>
            )}
          </div>
        </div>
      )}
      {tab === "Plans" && <Plans {...props} focus={focus} />}
      {tab === "Reviews" && (
        <div className="panel list">
          {!approvals.length && <p>No review requests yet.</p>}
          {approvals
            .slice()
            .reverse()
            .map((r) => (
              <section key={r.id}>
                <div className="row">
                  <strong>
                    v{r.version} · {label(r.stage)}
                  </strong>
                  <span className={"badge " + r.status}>{label(r.status)}</span>
                </div>
                <p>{r.reason || "No decision recorded"}</p>
                <small>
                  {r.reviewer || "Unassigned"} ·{" "}
                  {r.decidedAt
                    ? date(r.decidedAt)
                    : "Expiry " + date(r.expiresAt)}{" "}
                  · {r.policyVersion}
                </small>
                <pre>SHA-256 {r.digest}</pre>
              </section>
            ))}
        </div>
      )}
      {tab === "Activity" && (
        <div className="panel list">
          {w.history
            .slice()
            .reverse()
            .map((h) => (
              <section key={h.sequence}>
                <small>
                  {date(h.at)} · v{h.version}{" "}
                  {h.attempt ? " · attempt " + h.attempt : ""}
                </small>
                <div>
                  <strong>{h.stage ? label(h.stage) + " · " : ""}</strong>
                  {h.action.replaceAll("_", " ")}
                </div>
              </section>
            ))}
        </div>
      )}
    </section>
  );
}

function Plans({
  data: { workflow: w, plans },
  engineer,
  enabled,
  act,
  request,
  focus,
}: Props & { focus: string }) {
  const [stage, setStage] = useState(focus);
  const [version, setVersion] = useState(plans.at(-2)?.version);
  const [old, setOld] = useState<Task[]>();
  const [error, setError] = useState("");
  const url = root + "/" + w.id;
  useEffect(() => {
    if (!version) return;
    const controller = new AbortController();
    setError("");
    setOld(undefined);
    request<Task[]>(
      url + "/plans/" + version + "/graph",
      undefined,
      controller.signal,
    )
      .then(setOld)
      .catch((e) => {
        if (!controller.signal.aborted) setError(e.message);
      });
    return () => controller.abort();
  }, [version, url, request]);
  const allowed =
    engineer &&
    w.state !== "WAITING_FOR_CLARIFICATION" &&
    plans.filter((p) => ["REPLAN", "ROLLBACK"].includes(p.kind)).length < 3;
  return (
    <div className="panel list">
      {allowed && (
        <form
          className="revision"
          onSubmit={(e) => {
            e.preventDefault();
            const fields = new FormData(e.currentTarget);
            act(url + "/replan", {
              expectedVersion: w.version,
              stage,
              instruction: fields.get("instruction"),
              reason: fields.get("reason"),
              afterImplementation: fields.has("dependency"),
            });
          }}
        >
          <h2>Revise plan</h2>
          <label>
            Changed stage
            <select value={stage} onChange={(e) => setStage(e.target.value)}>
              {w.tasks.map((t) => (
                <option key={t.stage} value={t.stage}>
                  {label(t.stage)}
                </option>
              ))}
            </select>
          </label>
          <label>
            {stage === "REQUIREMENTS"
              ? "Replacement requirement"
              : "Revised instruction"}
            <textarea required name="instruction" maxLength={4000} />
          </label>
          {["DOCUMENTATION", "TESTS"].includes(stage) && (
            <label className="row">
              <input name="dependency" type="checkbox" /> Require implementation
              first
            </label>
          )}
          <label>
            Change reason
            <input required name="reason" maxLength={1000} />
          </label>
          <p>
            Downstream work will be invalidated. Fresh approval is required.
          </p>
          <button disabled={!enabled} className="primary">
            Create revision
          </button>
        </form>
      )}
      {!allowed && engineer && (
        <p>
          {w.state === "WAITING_FOR_CLARIFICATION"
            ? "Answer the clarification first."
            : "The three-revision limit has been reached."}
        </p>
      )}
      <h2>Version history</h2>
      {plans
        .slice()
        .reverse()
        .map((p) => (
          <section key={p.version}>
            <strong>
              v{p.version} · {label(p.kind)}
            </strong>{" "}
            {p.reason}
            <small>
              {p.actor} · {date(p.createdAt)}{" "}
              {p.sourceVersion ? " · from v" + p.sourceVersion : ""}
            </small>
          </section>
        ))}
      {version && (
        <>
          <h2>Compare with v{w.version}</h2>
          <label>
            Earlier plan
            <select
              value={version}
              onChange={(e) => setVersion(Number(e.target.value))}
            >
              {plans
                .filter((p) => p.version < w.version)
                .map((p) => (
                  <option value={p.version} key={p.version}>
                    v{p.version} · {p.requirement}
                  </option>
                ))}
            </select>
          </label>
          {error && <p role="alert">{error}</p>}
          {old?.map((t) => {
            const current = w.tasks.find((x) => x.stage === t.stage)!;
            const changed =
              current.output !== t.output ||
              current.instruction !== t.instruction ||
              current.requires.join() !== t.requires.join();
            return (
              <details key={t.stage}>
                <summary>
                  {label(t.stage)} ·{" "}
                  {changed
                    ? "Changed"
                    : current.reusedFrom
                      ? "Reused"
                      : "Unchanged"}
                </summary>
                <div className="compare">
                  {[t, current].map((task, i) => (
                    <div key={i}>
                      <b>v{i ? w.version : version}</b>
                      <small>
                        Depends on{" "}
                        {task.requires.map(label).join(", ") || "nothing"}
                      </small>
                      <p>{task.instruction}</p>
                      <pre>{task.output || label(task.state)}</pre>
                    </div>
                  ))}
                </div>
              </details>
            );
          })}
          {allowed && old && (
            <form
              onSubmit={(e) => {
                e.preventDefault();
                act(url + "/rollback", {
                  expectedVersion: w.version,
                  targetVersion: version,
                  reason: new FormData(e.currentTarget).get("reason"),
                });
              }}
            >
              <h3>Restore v{version} as a new draft</h3>
              <p>History is preserved. Both approval gates apply again.</p>
              <label>
                Rollback reason
                <input key={version} name="reason" required maxLength={1000} />
              </label>
              <button disabled={!enabled}>Restore v{version}</button>
            </form>
          )}
        </>
      )}
    </div>
  );
}
