import BenchmarkCompareTable from "../components/BenchmarkCompareTable";
import { useSelector } from "react-redux";
import { RootState } from "../main";
import LoadingModal from "../components/LoadingModal";
import AssetPieChart from "../components/AssetPieChart";
import PortfolioOverview from "../components/PortfolioOverview";
import { useGetAssetsQuery, useGetAssetInfosQuery } from "../functions/api";
import { getApiErrorMessages } from "../functions/helperFunctions";
import { Alert } from "react-bootstrap";
import LoginRequired from "../components/LoginRequired";

export default function Visualizer() {
  const { access } = useSelector((state: RootState) => state.user);

  // Fetch initial assets
  const {
    data: assetsRaw,
    isLoading: assetsLoading,
    error: assetsError,
  } = useGetAssetsQuery(undefined, { skip: !access });
  const assets = assetsRaw ?? [];

  // Derived tickers to trigger asset-info fetch
  const tickers = [...new Set(assets.map((a) => a.ticker))];

  // Fetch asset details
  const { isLoading: assetInfoLoading, error: assetInfoError } =
    useGetAssetInfosQuery(tickers, {
      skip: tickers.length === 0 || !access,
    });

  const isLoading = assetsLoading || assetInfoLoading;
  const error = assetsError || assetInfoError;

  if (!access) {
    return (
      <LoginRequired
        title="Portfolio Insights"
        message="Please sign in to visualize your portfolio performance and allocation."
        buttonText="Sign In to View"
      />
    );
  }

  // Stop at an error rather than mounting the children. Each child subscribes to the same
  // asset-info query, and RTK Query refetches a failed query when a new subscriber mounts;
  // the refetch flips isLoading back on, which unmounts them, so the page would loop.
  if (error) {
    return <Alert variant="danger">{getApiErrorMessages(error)}</Alert>;
  }

  return (
    <>
      <LoadingModal show={isLoading} />
      {!isLoading && (
        <>
          <PortfolioOverview />
          <AssetPieChart />
          <BenchmarkCompareTable />
        </>
      )}
    </>
  );
}
