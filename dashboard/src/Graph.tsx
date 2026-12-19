import { useEffect, useMemo, useRef } from "react";
import {
  ReactFlow,
  Handle,
  Position,
  Background,
  Controls,
  type Node,
  type NodeProps,
  type ReactFlowInstance,
} from "@xyflow/react";
import "@xyflow/react/dist/style.css";
import {
  Check,
  Circle,
  CircleAlert,
  LoaderCircle,
  RotateCcw,
  X,
} from "lucide-react";
import { label, type Task } from "./api";

type TaskNode = Node<
  { task: Task; active: boolean; choose: () => void },
  "task"
>;
function Stage({ data: { task, active, choose } }: NodeProps<TaskNode>) {
  const Icon = task.reusedFrom
    ? RotateCcw
    : task.state === "SUCCEEDED"
      ? Check
      : task.state === "RUNNING"
        ? LoaderCircle
        : task.state === "BLOCKED"
          ? CircleAlert
          : ["CANCELLED", "FAILED"].includes(task.state)
            ? X
            : Circle;
  return (
    <>
      <Handle type="target" position={Position.Top} />
      <button
        className={"stage " + task.state + (active ? " selected" : "")}
        onClick={choose}
        aria-pressed={active}
      >
        <i>
          <Icon size={15} />
        </i>
        <span>
          {label(task.stage)}
          <small>
            {task.reusedFrom
              ? "Reused · v" + task.reusedFrom
              : label(task.state)}
          </small>
        </span>
      </button>
      <Handle type="source" position={Position.Bottom} />
    </>
  );
}
const nodeTypes = { task: Stage };
const fit = { padding: 0.08, maxZoom: 1.15 };

export function Graph({
  tasks,
  selected,
  onSelect,
}: {
  tasks: Task[];
  selected: string;
  onSelect: (s: string) => void;
}) {
  const canvas = useRef<HTMLDivElement>(null);
  const flow = useRef<ReactFlowInstance<TaskNode> | null>(null);
  useEffect(() => {
    const observer = new ResizeObserver(() => flow.current?.fitView(fit));
    observer.observe(canvas.current!);
    return () => observer.disconnect();
  }, []);
  const { nodes, edges } = useMemo(() => {
    const depths = new Map<string, number>();
    const byStage = new Map(tasks.map((t) => [t.stage, t]));
    function depth(stage: string): number {
      if (!depths.has(stage))
        depths.set(
          stage,
          1 + Math.max(-1, ...byStage.get(stage)!.requires.map(depth)),
        );
      return depths.get(stage)!;
    }
    const nodes: TaskNode[] = tasks.map((task) => {
      const level = depth(task.stage);
      const peers = tasks.filter((t) => depth(t.stage) === level);
      return {
        id: task.stage,
        type: "task",
        position: {
          x: (peers.indexOf(task) - (peers.length - 1) / 2) * 192,
          y: level * 96,
        },
        data: {
          task,
          active: selected === task.stage,
          choose: () => onSelect(task.stage),
        },
      };
    });
    const edges = tasks.flatMap((t) =>
      t.requires.map((source) => ({
        id: source + "-" + t.stage,
        source,
        target: t.stage,
        animated: t.state === "RUNNING",
        style: {
          stroke:
            byStage.get(source)?.state === "SUCCEEDED" ? "#43a897" : "#aebccc",
          strokeWidth: 1.7,
        },
      })),
    );
    return { nodes, edges };
  }, [tasks, selected, onSelect]);
  return (
    <div className="canvas" ref={canvas}>
      <ReactFlow<TaskNode>
        nodes={nodes}
        edges={edges}
        nodeTypes={nodeTypes}
        onInit={(instance) => {
          flow.current = instance;
        }}
        fitView
        fitViewOptions={fit}
        nodesDraggable={false}
        nodesConnectable={false}
        elementsSelectable={false}
        minZoom={0.38}
        zoomOnScroll={false}
        preventScrolling={false}
        deleteKeyCode={null}
      >
        <Background color="#cbd6df" gap={18} size={1.15} />
        <Controls showInteractive={false} />
      </ReactFlow>
    </div>
  );
}
