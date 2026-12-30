import { apiSlice, idempotentPost, type IdempotentArg } from "@/store/api/apiSlice";
import type {
  AccountResponse,
  AccountsResponse,
  ActualTransactionRequest,
  ActualTransactionResponse,
  ActualTransactionType,
  CreateAccountRequest,
  UpdateAccountRequest,
} from "@/types/api";
import type { MonthString } from "@/lib/dates";

export interface ListActualTransactionsArgs {
  month?: MonthString;
  type?: ActualTransactionType;
  accountId?: string;
}

export const actualApi = apiSlice.injectEndpoints({
  endpoints: (build) => ({
    getAccounts: build.query<AccountsResponse, boolean | void>({
      query: (includeArchived) =>
        `actual/accounts${includeArchived ? "?includeArchived=true" : ""}`,
      providesTags: ["Accounts"],
    }),
    createAccount: build.mutation<AccountResponse, IdempotentArg<CreateAccountRequest>>({
      query: (arg) => idempotentPost("actual/accounts", arg),
      invalidatesTags: ["Accounts", "Reports"],
    }),
    updateAccount: build.mutation<
      AccountResponse,
      { id: string; body: UpdateAccountRequest }
    >({
      query: ({ id, body }) => ({
        url: `actual/accounts/${id}`,
        method: "PUT",
        body,
      }),
      invalidatesTags: ["Accounts", "Reports"],
    }),
    deleteAccount: build.mutation<void, string>({
      query: (id) => ({ url: `actual/accounts/${id}`, method: "DELETE" }),
      invalidatesTags: ["Accounts", "Reports"],
    }),
    getActualTransactions: build.query<
      ActualTransactionResponse[],
      ListActualTransactionsArgs | void
    >({
      query: (args) => {
        const params = new URLSearchParams();
        if (args?.month) params.set("month", args.month);
        if (args?.type) params.set("type", args.type);
        if (args?.accountId) params.set("accountId", args.accountId);
        const qs = params.toString();
        return `actual/transactions${qs ? `?${qs}` : ""}`;
      },
      providesTags: ["ActualTransactions"],
    }),
    addActualTransaction: build.mutation<
      ActualTransactionResponse,
      IdempotentArg<ActualTransactionRequest>
    >({
      query: (arg) => idempotentPost("actual/transactions", arg),
      invalidatesTags: [
        "Dashboard",
        "ActualTransactions",
        "Accounts",
        "Reports",
        "Comparison",
      ],
    }),
    updateActualTransaction: build.mutation<
      ActualTransactionResponse,
      { id: string; body: ActualTransactionRequest }
    >({
      query: ({ id, body }) => ({
        url: `actual/transactions/${id}`,
        method: "PUT",
        body,
      }),
      invalidatesTags: [
        "Dashboard",
        "ActualTransactions",
        "Accounts",
        "Reports",
        "Comparison",
      ],
    }),
    deleteActualTransaction: build.mutation<void, string>({
      query: (id) => ({ url: `actual/transactions/${id}`, method: "DELETE" }),
      invalidatesTags: [
        "Dashboard",
        "ActualTransactions",
        "Accounts",
        "Reports",
        // Deleting a confirmed recurring entry reopens its month (M14).
        "Recurring",
        "Comparison",
      ],
    }),
  }),
});

export const {
  useGetAccountsQuery,
  useCreateAccountMutation,
  useUpdateAccountMutation,
  useDeleteAccountMutation,
  useGetActualTransactionsQuery,
  useAddActualTransactionMutation,
  useUpdateActualTransactionMutation,
  useDeleteActualTransactionMutation,
} = actualApi;
