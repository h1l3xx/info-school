import { afterEach, describe, expect, it, vi } from "vitest";
import { act, create, ReactTestRenderer } from "react-test-renderer";
import ReleaseInfo from "./ReleaseInfo";

let root: ReactTestRenderer | undefined;
afterEach(() => {
  if (root) act(() => root!.unmount());
  root = undefined;
  vi.unstubAllGlobals();
});

const release = { version: "1.2.0", revision: "1234567890abcdef" };
const response = (data: unknown, ok = true) => ({ ok, json: async () => data });
const rendered = () => JSON.stringify(root!.toJSON());

describe("installed release information", () => {
  it("loads both components without cache and shows their installed version", async () => {
    const fetchMock = vi.fn().mockResolvedValue(response(release));
    vi.stubGlobal("fetch", fetchMock);
    await act(async () => { root = create(<ReleaseInfo />); });
    expect(fetchMock.mock.calls.map(([path]) => path)).toEqual(["/version.json", "/version"]);
    expect(fetchMock.mock.calls[0][1].cache).toBe("no-store");
    expect(rendered()).toContain("1.2.0");
    expect(rendered()).toContain("1234567890ab");
    expect(rendered()).toContain("Компоненты одной сборки.");
    const signal = fetchMock.mock.calls[0][1].signal;
    act(() => root!.unmount());
    root = undefined;
    expect(signal.aborted).toBe(true);
  });

  it("reports different revisions instead of claiming the update is complete", async () => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValueOnce(response(release))
      .mockResolvedValueOnce(response({ ...release, revision: "previous" })));
    await act(async () => { root = create(<ReleaseInfo />); });
    expect(rendered()).toContain("Компоненты разных сборок.");
    expect(rendered()).not.toContain("Компоненты одной сборки.");
  });

  it.each([response({}, false), response({ version: 12 })])("keeps the page usable when metadata is unavailable or invalid", async (result) => {
    vi.stubGlobal("fetch", vi.fn().mockResolvedValue(result));
    await act(async () => { root = create(<ReleaseInfo />); });
    expect(rendered()).toContain("Сведения о версии временно недоступны.");
    expect(rendered()).not.toContain("Компоненты одной сборки.");
  });
});
