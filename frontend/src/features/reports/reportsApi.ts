import { apiSlice } from "@/store/api/apiSlice";
import type {
  ActualMonthlyReport,
  ActualWeeklyReport,
  ComparisonResponse,
  IdealMonthlyReport,
  IdealWeeklyReport,
  ReportDomain,
  SplitMonthlyReport,
  SplitWeeklyReport,
} from "@/types/api";

export interface ReportArgs {
  /** weekly: any date inside the wanted Monday-Sunday week; monthly: yyyy-MM */
  ref?: string;
}

/**
 * Reports and comparison provide cache tags invalidated by domain mutations
 * so navigating back after creating/editing/deleting always shows fresh data
 * (review flaw U3).
 */
export const reportsApi = apiSlice.injectEndpoints({
  endpoints: (build) => ({
    getIdealWeekly: build.query<IdealWeeklyReport, ReportArgs | void>({
      query: (args) => `reports/ideal/weekly${refQ(args?.ref)}`,
      providesTags: ["Reports"],
    }),
    getIdealMonthly: build.query<IdealMonthlyReport, ReportArgs | void>({
      query: (args) => `reports/ideal/monthly${refQ(args?.ref)}`,
      providesTags: ["Reports"],
    }),
    getActualWeekly: build.query<ActualWeeklyReport, ReportArgs | void>({
      query: (args) => `reports/actual/weekly${refQ(args?.ref)}`,
      providesTags: ["Reports"],
    }),
    getActualMonthly: build.query<ActualMonthlyReport, ReportArgs | void>({
      query: (args) => `reports/actual/monthly${refQ(args?.ref)}`,
      providesTags: ["Reports"],
    }),
    getSplitsWeekly: build.query<SplitWeeklyReport, ReportArgs | void>({
      query: (args) => `reports/splits/weekly${refQ(args?.ref)}`,
      providesTags: ["Reports"],
    }),
    getSplitsMonthly: build.query<SplitMonthlyReport, ReportArgs | void>({
      query: (args) => `reports/splits/monthly${refQ(args?.ref)}`,
      providesTags: ["Reports"],
    }),
    getComparison: build.query<ComparisonResponse, ReportArgs | void>({
      query: (args) => `comparison${args?.ref ? `?month=${args.ref}` : ""}`,
      providesTags: ["Comparison"],
    }),
  }),
});

function refQ(ref?: string): string {
  return ref ? `?ref=${ref}` : "";
}

export const {
  useGetIdealWeeklyQuery,
  useGetIdealMonthlyQuery,
  useGetActualWeeklyQuery,
  useGetActualMonthlyQuery,
  useGetSplitsWeeklyQuery,
  useGetSplitsMonthlyQuery,
  useGetComparisonQuery,
} = reportsApi;

export const reportDomains: ReportDomain[] = ["ideal", "actual", "splits"];

export function isReportDomain(v: string): v is ReportDomain {
  return (reportDomains as string[]).includes(v);
}
