import { afterEach, describe, expect, it, vi } from "vitest";
import { act, create, ReactTestRenderer } from "react-test-renderer";
import { useApiResource } from "./useApiResource";
import { api } from "../api";

vi.mock("../api", () => ({ api: vi.fn() }));

function deferred() {
  let resolve!: (value: string) => void;
  let reject!: (reason: Error) => void;
  const promise = new Promise<string>((yes, no) => { resolve = yes; reject = no; });
  return { promise, resolve, reject };
}

function Resource({ path }: { path: string | null }) {
  const state = useApiResource<string>(path);
  return <div>{state.data ?? state.error ?? (state.loading ? "loading" : "empty")}</div>;
}

let root: ReactTestRenderer | undefined;
afterEach(() => { if (root) act(() => root!.unmount()); root = undefined; vi.resetAllMocks(); });

describe("request-key isolation", () => {
  it("old child/filter responses cannot overwrite the new result even if transport ignores abort", async () => {
    const old = deferred(), current = deferred();
    vi.mocked(api).mockReturnValueOnce(old.promise).mockReturnValueOnce(current.promise);
    act(() => { root = create(<Resource path="/student/1" />); });
    const signal = vi.mocked(api).mock.calls[0][1]!.signal;
    act(() => { root!.update(<Resource path="/student/2" />); });
    expect(signal!.aborted).toBe(true);
    await act(async () => { current.resolve("child 2"); });
    await act(async () => { old.resolve("child 1"); });
    expect(root!.toJSON()).toEqual({ type: "div", props: {}, children: ["child 2"] });
  });

  it("clears previous data while the new key loads and does not retain it on error", async () => {
    const first = deferred(), next = deferred();
    vi.mocked(api).mockReturnValueOnce(first.promise).mockReturnValueOnce(next.promise);
    act(() => { root = create(<Resource path="/topic/1" />); });
    await act(async () => { first.resolve("old result"); });
    act(() => { root!.update(<Resource path="/topic/2" />); });
    expect(root!.toJSON()).toEqual({ type: "div", props: {}, children: ["loading"] });
    await act(async () => { next.reject(new Error("failed")); });
    expect(root!.toJSON()).toEqual({ type: "div", props: {}, children: ["failed"] });
  });

  it("ignores stale errors and releases data when the key becomes null", async () => {
    const old = deferred(), current = deferred();
    vi.mocked(api).mockReturnValueOnce(old.promise).mockReturnValueOnce(current.promise);
    act(() => { root = create(<Resource path="/old" />); });
    act(() => { root!.update(<Resource path="/new" />); });
    await act(async () => { current.resolve("new"); old.reject(new Error("stale")); });
    expect(root!.toJSON()).toEqual({ type: "div", props: {}, children: ["new"] });
    act(() => { root!.update(<Resource path={null} />); });
    expect(root!.toJSON()).toEqual({ type: "div", props: {}, children: ["empty"] });
  });

  it("unmount cancels requests without delivering a later state update", async () => {
    const pending = deferred();
    vi.mocked(api).mockReturnValueOnce(pending.promise);
    act(() => { root = create(<Resource path="/stats" />); });
    const signal = vi.mocked(api).mock.calls[0][1]!.signal;
    act(() => { root!.unmount(); });
    expect(signal!.aborted).toBe(true);
    await act(async () => { pending.resolve("late"); });
  });
});
