/// <reference types="vite/client" />
// @vitest-environment jsdom
import { screen } from "@testing-library/react";
import { expect, describe, it } from "vitest";
import "@testing-library/jest-dom";
import { http, delay } from "msw";
import AccountList from "../src/components/AccountList";
import AssetTable from "../src/components/AssetTable";
import AssetTickerTable from "../src/components/AssetTickerTable";
import { createTestStore, renderWithProviders } from "./testutils";
import {
  ASSET_INFO_BATCH_SIZE,
  djangoApi,
} from "../src/functions/api/djangoApi";
import { server } from "./mocks/server";

const djangoBaseUrl = (import.meta.env.VITE_APP_DJANGO_URL || "").endsWith("/")
  ? import.meta.env.VITE_APP_DJANGO_URL
  : `${import.meta.env.VITE_APP_DJANGO_URL}/`;

const portfolioApiBaseUrl = djangoBaseUrl + "portfolio/api/";

const authenticatedState = {
  user: { access: "fake-token", refresh: "fake-refresh", username: "testuser" },
};

describe("AccountList", () => {
  it("renders account names and calculates balances correctly", async () => {
    renderWithProviders(<AccountList />, {
      preloadedState: authenticatedState,
    });

    expect(await screen.findByText("Taxable Brokerage")).toBeInTheDocument();
    expect(await screen.findByText("Roth IRA")).toBeInTheDocument();

    expect(await screen.findByText("$5,000.00")).toBeInTheDocument();
    expect(await screen.findByText("$4,000.00")).toBeInTheDocument();
    expect(await screen.findByText(/\$98\.04 \(2\.00%\)/)).toBeInTheDocument();
    expect(
      await screen.findByText(/-\$40\.40 \(-1\.00%\)/),
    ).toBeInTheDocument();
  });
});

describe("AssetTable", () => {
  it("shows Loading... while asset info loads, then resolves", async () => {
    server.use(
      http.get(`${portfolioApiBaseUrl}asset-info/`, async () => {
        await delay(500);
        return Response.json(
          {
            data: [
              {
                ticker: "MSFT",
                short_name: "Microsoft Corporation",
                long_name: "Microsoft Corporation",
                type: "EQUITY",
                current_price: 500,
                percent_change_daily: 0.02,
              },
            ],
          },
          { status: 200 },
        );
      }),
    );

    renderWithProviders(<AssetTable />, { preloadedState: authenticatedState });

    expect(await screen.findByText("Assets Owned")).toBeInTheDocument();
    expect(await screen.findByText("MSFT")).toBeInTheDocument();

    const loadingElements = await screen.findAllByText("Loading...");
    expect(loadingElements.length).toBeGreaterThan(0);

    expect(
      await screen.findByText("Microsoft Corporation"),
    ).toBeInTheDocument();
    expect(screen.queryByText("Loading...")).not.toBeInTheDocument();
  });
});

describe("AssetTickerTable", () => {
  it("shows Loading... while asset info loads, then resolves with price", async () => {
    server.use(
      http.get(`${portfolioApiBaseUrl}asset-info/`, async () => {
        await delay(500);
        return Response.json(
          {
            data: [
              {
                ticker: "AAPL",
                short_name: "Apple Inc.",
                long_name: "Apple Inc.",
                type: "EQUITY",
                current_price: 150,
                percent_change_daily: -0.01,
              },
            ],
          },
          { status: 200 },
        );
      }),
    );

    renderWithProviders(<AssetTickerTable ticker="AAPL" />, {
      preloadedState: authenticatedState,
    });

    expect(await screen.findByText("Purchased Assets")).toBeInTheDocument();

    const loadingElements = await screen.findAllByText("Loading...");
    expect(loadingElements.length).toBeGreaterThan(0);

    expect(await screen.findByText("$3,000.00")).toBeInTheDocument();
    expect(screen.queryByText("Loading...")).not.toBeInTheDocument();
  });
});

describe("getAssetInfos batching", () => {
  const rawEquity = (ticker: string) => ({
    ticker,
    short_name: ticker,
    long_name: ticker,
    type: "EQUITY",
    current_price: 10,
    percent_change_daily: 0,
  });

  it("splits tickers past the server cap into batches and merges the results", async () => {
    const requested: string[][] = [];
    server.use(
      http.get(`${portfolioApiBaseUrl}asset-info/`, ({ request }) => {
        const tickers = (
          new URL(request.url).searchParams.get("tickers") ?? ""
        ).split(",");
        requested.push(tickers);
        return Response.json({ data: tickers.map(rawEquity), errors: [] });
      }),
    );
    const tickers = Array.from({ length: 34 }, (_, i) => `T${i}`);
    const store = createTestStore();

    const result = await store.dispatch(
      djangoApi.endpoints.getAssetInfos.initiate([...tickers, "T0"]),
    );

    expect(requested.map((batch) => batch.length)).toEqual([
      ASSET_INFO_BATCH_SIZE,
      34 - ASSET_INFO_BATCH_SIZE,
    ]);
    expect(Object.keys(result.data ?? {}).sort()).toEqual([...tickers].sort());
  });

  it("fails the whole query when any batch fails", async () => {
    server.use(
      http.get(`${portfolioApiBaseUrl}asset-info/`, ({ request }) => {
        const tickers = (
          new URL(request.url).searchParams.get("tickers") ?? ""
        ).split(",");
        if (tickers.includes("T30")) {
          return Response.json(
            { tickers: "Quote unavailable" },
            { status: 400 },
          );
        }
        return Response.json({ data: tickers.map(rawEquity), errors: [] });
      }),
    );
    const store = createTestStore();

    const result = await store.dispatch(
      djangoApi.endpoints.getAssetInfos.initiate(
        Array.from({ length: 34 }, (_, i) => `T${i}`),
      ),
    );

    expect(result.data).toBeUndefined();
    expect(result.error).toMatchObject({ status: 400 });
  });
});
