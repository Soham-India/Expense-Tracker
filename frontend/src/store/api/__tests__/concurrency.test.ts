import { configureStore } from "@reduxjs/toolkit";
import { afterEach, beforeEach, describe, expect, it, vi } from "vitest";
import { actualApi } from "@/features/actual/actualApi";
import { reportsApi } from "@/features/reports/reportsApi";
import { apiSlice } from "@/store/api/apiSlice";
import authReducer from "@/store/slices/authSlice";

const body = { type: "OUTGOING", amount: 40, date: "2026-08-14" } as const;

function makeStore() {
  return configureStore({
    reducer: { auth: authReducer, [apiSlice.reducerPath]: apiSlice.reducer },
    middleware: (getDefault) => getDefault().concat(apiSlice.middleware),
  });
}

/** Requests actually sent, so the tests cover the wire and not the types. */
let requests: Request[];
let status: number;

beforeEach(() => {
  requests = [];
  status = 200;
  const RealRequest = globalThis.Request;
  vi.stubGlobal(
    "Request",
    class extends RealRequest {
      constructor(input: RequestInfo | URL, init?: RequestInit) {
        super(typeof input === "string" ? new URL(input, "http://app.test") : input, init);
      }
    },
  );
  vi.stubGlobal("fetch", async (request: Request) => {
    requests.push(request.clone());
    return Response.json({ message: "stale" }, { status });
  });
});

afterEach(() => vi.unstubAllGlobals());

describe("writes that must survive retries and concurrent edits", () => {
  it("sends the key as a header and only the data as the body", async () => {
    await makeStore().dispatch(
      actualApi.endpoints.addActualTransaction.initiate({ data: body, idempotencyKey: "k-1" }),
    );
    expect(requests[0].headers.get("Idempotency-Key")).toBe("k-1");
    expect(await requests[0].json()).toEqual(body);
  });

  it("sends the version, and refetches when the server says it is stale", async () => {
    const store = makeStore();
    await store.dispatch(actualApi.endpoints.getActualTransactions.initiate({ month: "2026-08" }));
    status = 409;
    const result = await store.dispatch(
      actualApi.endpoints.updateActualTransaction.initiate({
        id: "t1",
        body: { ...body, version: 3 },
      }),
    );
    expect(result.error).toMatchObject({ status: 409 });
    expect(await requests[1].json()).toMatchObject({ version: 3 });
    // Without this the form would keep offering the version that just failed.
    await vi.waitFor(() => expect(requests).toHaveLength(3));
    expect(requests[2].method).toBe("GET");
  });

  it("refreshes an open report after a new transaction", async () => {
    const store = makeStore();
    await store.dispatch(reportsApi.endpoints.getActualMonthly.initiate({ ref: "2026-08" }));
    await store.dispatch(
      actualApi.endpoints.addActualTransaction.initiate({ data: body, idempotencyKey: "k-2" }),
    );
    await vi.waitFor(() =>
      expect(requests.filter((r) => r.url.includes("reports/actual/monthly"))).toHaveLength(2),
    );
  });
});
