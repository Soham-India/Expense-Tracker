import { beforeEach, describe, expect, it, vi } from "vitest";
import { fireEvent, render, screen, waitFor } from "@testing-library/react";
import { AccountFormDialog } from "@/features/actual/AccountFormDialog";
import { SplitExpenseEditor } from "@/features/splits/SplitExpenseEditor";
import { SettlementFormDialog } from "@/features/splits/SettlementFormDialog";
import { SettlementsTab } from "@/features/splits/SettlementsTab";
import { SplitsWeeklyReport } from "@/features/reports/SplitsWeeklyReport";
import { SplitsMonthlyReport } from "@/features/reports/SplitsMonthlyReport";
import { IdealWeeklyReport } from "@/features/reports/IdealWeeklyReport";
import { IdealMonthlyReport } from "@/features/reports/IdealMonthlyReport";
import { ActualMonthlyReport } from "@/features/reports/ActualMonthlyReport";
import type {
  ActualMonthlyReport as ActualMonthlyReportType,
  IdealMonthlyReport as IdealMonthlyReportType,
  IdealWeeklyReport as IdealWeeklyReportType,
  PersonResponse,
  SettlementResponse,
  SplitExpenseResponse,
  SplitMonthlyReport as SplitMonthlyReportType,
  SplitWeeklyReport as SplitWeeklyReportType,
} from "@/types/api";

// ---------------------------------------------------------------------------
// Hoisted mocks
// ---------------------------------------------------------------------------

const mocks = vi.hoisted(() => ({
  dispatch: vi.fn(),
  quickAddSplitsPrefill: undefined as unknown,
  people: [] as PersonResponse[],
  peopleLoading: false,
  settlements: [] as SettlementResponse[],
  splitsWeekly: undefined as SplitWeeklyReportType | undefined,
  splitsMonthly: undefined as SplitMonthlyReportType | undefined,
  idealWeekly: undefined as IdealWeeklyReportType | undefined,
  idealMonthly: undefined as IdealMonthlyReportType | undefined,
  actualMonthly: undefined as ActualMonthlyReportType | undefined,
  addSplitExpense: vi.fn(),
  updateSplitExpense: vi.fn(),
  createSettlement: vi.fn(),
  updateSettlement: vi.fn(),
  createAccount: vi.fn(),
  updateAccount: vi.fn(),
}));

vi.mock("@/store/hooks", () => ({
  useAppDispatch: () => mocks.dispatch,
  useAppSelector: (selector: (s: unknown) => unknown) =>
    selector({
      ui: { quickAdd: { prefill: { splits: mocks.quickAddSplitsPrefill } } },
      auth: { user: { timezone: "UTC" } },
    }),
}));

vi.mock("@/components/ui/toast", () => ({
  toast: {
    success: vi.fn(),
    error: vi.fn(),
    info: vi.fn(),
  },
}));

vi.mock("@/components/charts/Charts", async () => {
  const actual = await vi.importActual<typeof import("@/components/charts/Charts")>(
    "@/components/charts/Charts",
  );
  return {
    ...actual,
    MoneyBarChart: () => <div data-testid="money-bar-chart" />,
    MoneyLineChart: () => <div data-testid="money-line-chart" />,
  };
});

vi.mock("@/features/splits/splitsApi", () => ({
  useGetPeopleQuery: () => ({
    data: mocks.people,
    isLoading: mocks.peopleLoading,
    isError: false,
    error: undefined,
    refetch: vi.fn(),
  }),
  useGetGroupsQuery: () => ({ data: [] }),
  useAddSplitExpenseMutation: () => [
    (arg: unknown) => ({
      unwrap: () => mocks.addSplitExpense(arg),
    }),
    { isLoading: false },
  ],
  useUpdateSplitExpenseMutation: () => [
    (arg: unknown) => ({
      unwrap: () => mocks.updateSplitExpense(arg),
    }),
    { isLoading: false },
  ],
  useCreateSettlementMutation: () => [
    (arg: unknown) => ({
      unwrap: () => mocks.createSettlement(arg),
    }),
    { isLoading: false },
  ],
  useUpdateSettlementMutation: () => [
    (arg: unknown) => ({
      unwrap: () => mocks.updateSettlement(arg),
    }),
    { isLoading: false },
  ],
  useGetSettlementsQuery: () => ({
    currentData: mocks.settlements,
    isFetching: false,
    isError: false,
    error: undefined,
    refetch: vi.fn(),
  }),
}));

vi.mock("@/features/actual/actualApi", () => ({
  useGetActualTransactionsQuery: () => ({ data: [] }),
  useCreateAccountMutation: () => [
    (arg: unknown) => ({
      unwrap: () => mocks.createAccount(arg),
    }),
    { isLoading: false },
  ],
  useUpdateAccountMutation: () => [
    (arg: unknown) => ({
      unwrap: () => mocks.updateAccount(arg),
    }),
    { isLoading: false },
  ],
}));

vi.mock("@/features/reports/reportsApi", () => ({
  useGetSplitsWeeklyQuery: () => ({
    currentData: mocks.splitsWeekly,
    isFetching: false,
    isError: false,
    error: undefined,
    refetch: vi.fn(),
  }),
  useGetSplitsMonthlyQuery: () => ({
    currentData: mocks.splitsMonthly,
    isFetching: false,
    isError: false,
    error: undefined,
    refetch: vi.fn(),
  }),
  useGetIdealWeeklyQuery: () => ({
    currentData: mocks.idealWeekly,
    isFetching: false,
    isError: false,
    error: undefined,
    refetch: vi.fn(),
  }),
  useGetIdealMonthlyQuery: () => ({
    currentData: mocks.idealMonthly,
    isFetching: false,
    isError: false,
    error: undefined,
    refetch: vi.fn(),
  }),
  useGetActualMonthlyQuery: () => ({
    currentData: mocks.actualMonthly,
    isFetching: false,
    isError: false,
    error: undefined,
    refetch: vi.fn(),
  }),
}));

// ---------------------------------------------------------------------------
// Fixtures
// ---------------------------------------------------------------------------

const SELF: PersonResponse = {
  id: "p-self",
  name: "Me",
  contactInfo: null,
  self: true,
  archived: false,
  version: 0,
};

const ALICE: PersonResponse = {
  id: "p-alice",
  name: "Alice",
  contactInfo: null,
  self: false,
  archived: false,
  version: 0,
};

const BOB_ARCHIVED: PersonResponse = {
  id: "p-bob",
  name: "Bob",
  contactInfo: null,
  self: false,
  archived: true,
  version: 1,
};

const EVE_ARCHIVED: PersonResponse = {
  id: "p-eve",
  name: "Eve",
  contactInfo: null,
  self: false,
  archived: true,
  version: 1,
};

beforeEach(() => {
  vi.clearAllMocks();
  mocks.quickAddSplitsPrefill = undefined;
  mocks.people = [SELF, ALICE, BOB_ARCHIVED, EVE_ARCHIVED];
  mocks.peopleLoading = false;
  mocks.settlements = [];
  mocks.addSplitExpense.mockResolvedValue({});
  mocks.updateSplitExpense.mockResolvedValue({});
  mocks.createSettlement.mockResolvedValue({});
  mocks.updateSettlement.mockResolvedValue({});
  mocks.createAccount.mockResolvedValue({});
  mocks.updateAccount.mockResolvedValue({});
});

// ---------------------------------------------------------------------------
// Tests for M1, M3, M4, M5, M6, M7, M8, M11, M13, M15, M16, M17
// ---------------------------------------------------------------------------

describe("SplitExpenseEditor (M1, M6)", () => {
  it("defaults payer to self and blocks submit when paid amounts do not equal total (M1)", async () => {
    render(<SplitExpenseEditor onSuccess={vi.fn()} />);

    const totalInput = await screen.findByLabelText(/Total amount/i);
    fireEvent.change(totalInput, { target: { value: "300" } });

    const selfPaidInput = screen.getByLabelText("Amount Me paid") as HTMLInputElement;
    await waitFor(() => expect(selfPaidInput.value).toBe("300"));

    // Include Alice and set paid amounts so they only sum to 200 != 300
    fireEvent.click(screen.getByLabelText("Include Alice"));
    fireEvent.change(selfPaidInput, { target: { value: "200" } });

    fireEvent.click(screen.getByRole("button", { name: "Add split expense" }));

    expect(await screen.findByRole("alert")).toHaveTextContent(
      /Paid amounts must sum to the total \(300\.00\), currently 200\.00/i,
    );
    expect(mocks.addSplitExpense).not.toHaveBeenCalled();
  });

  it("hides archived people on create, but preserves existing archived participants on edit (M6)", async () => {
    const { unmount } = render(<SplitExpenseEditor onSuccess={vi.fn()} />);
    await screen.findByLabelText(/Total amount/i);
    expect(screen.queryByText(/Bob/)).toBeNull();
    expect(screen.queryByText(/Eve/)).toBeNull();
    unmount();

    const oldExpense: SplitExpenseResponse = {
      id: "exp-1",
      groupId: null,
      groupName: null,
      createdByPersonId: SELF.id,
      createdByPersonName: SELF.name,
      totalAmount: 200,
      splitMethod: "EQUAL",
      description: "Legacy trip",
      date: "2026-01-15",
      version: 2,
      participants: [
        {
          personId: SELF.id,
          personName: SELF.name,
          shareAmount: 100,
          paidAmount: 200,
          splitPercentage: null,
          splitUnits: null,
        },
        {
          personId: BOB_ARCHIVED.id,
          personName: BOB_ARCHIVED.name,
          shareAmount: 100,
          paidAmount: 0,
          splitPercentage: null,
          splitUnits: null,
        },
      ],
    };

    render(<SplitExpenseEditor expense={oldExpense} onSuccess={vi.fn()} />);
    expect(await screen.findByText("Bob")).toBeInTheDocument();
    expect(screen.getByText("(archived)")).toBeInTheDocument();
    expect(screen.queryByText(/Eve/)).toBeNull();
  });
});

describe("SettlementFormDialog & SettlementsTab (M4, M5)", () => {
  it("resets stale amount and direction when reopened for another person (M4)", async () => {
    const onClose = vi.fn();
    const { rerender } = render(
      <SettlementFormDialog
        open={true}
        onClose={onClose}
        defaultFromPersonId={ALICE.id}
        defaultToPersonId={SELF.id}
        defaultAmount={150}
      />,
    );

    const amountInput = (await screen.findByLabelText(/Amount/i)) as HTMLInputElement;
    await waitFor(() => expect(amountInput.value).toBe("150"));

    // User types a temporary value, cancels, then opens dialog for Bob with 420
    fireEvent.change(amountInput, { target: { value: "99" } });
    expect(amountInput.value).toBe("99");

    rerender(
      <SettlementFormDialog
        open={false}
        onClose={onClose}
        defaultFromPersonId={ALICE.id}
        defaultToPersonId={SELF.id}
        defaultAmount={150}
      />,
    );
    rerender(
      <SettlementFormDialog
        open={true}
        onClose={onClose}
        defaultFromPersonId={BOB_ARCHIVED.id}
        defaultToPersonId={SELF.id}
        defaultAmount={420}
      />,
    );

    const reopenedAmount = (await screen.findByLabelText(/Amount/i)) as HTMLInputElement;
    await waitFor(() => expect(reopenedAmount.value).toBe("420"));
  });

  it("renders Edit and Delete actions in SettlementsTab and submits settlement updates with version (M5)", async () => {
    const settlement: SettlementResponse = {
      id: "set-1",
      fromPersonId: ALICE.id,
      fromPersonName: "Alice",
      toPersonId: SELF.id,
      toPersonName: "Me",
      amount: 120,
      date: "2026-06-10",
      note: "Lunch payback",
      actualTransactionId: null,
      createdAt: "2026-06-10T10:00:00Z",
      version: 3,
    };
    mocks.settlements = [settlement];

    const onEdit = vi.fn();
    const onDelete = vi.fn();
    render(
      <SettlementsTab
        month="2026-06"
        onShiftMonth={vi.fn()}
        onRecord={vi.fn()}
        onEdit={onEdit}
        onDelete={onDelete}
      />,
    );

    fireEvent.click(
      screen.getByRole("button", { name: "Edit Alice to Me settlement" }),
    );
    expect(onEdit).toHaveBeenCalledWith(settlement);

    fireEvent.click(
      screen.getByRole("button", { name: "Delete Alice to Me settlement" }),
    );
    expect(onDelete).toHaveBeenCalledWith(settlement);

    render(
      <SettlementFormDialog
        open={true}
        onClose={vi.fn()}
        settlement={settlement}
      />,
    );
    const amt = (await screen.findByLabelText(/Amount/i)) as HTMLInputElement;
    await waitFor(() => expect(amt.value).toBe("120"));
    fireEvent.change(amt, { target: { value: "135" } });
    fireEvent.click(screen.getByRole("button", { name: "Save changes" }));

    await waitFor(() =>
      expect(mocks.updateSettlement).toHaveBeenCalledWith({
        id: "set-1",
        body: expect.objectContaining({
          fromPersonId: ALICE.id,
          toPersonId: SELF.id,
          amount: 135,
          version: 3,
        }),
      }),
    );
  });
});

describe("Reports money correctness UI (M3, M7, M11, M13, M15, M16)", () => {
  it("renders positive netWithMe as 'owes you' (green) and negative as 'you owe' (red) with balanceAsOf (M3, M11)", () => {
    mocks.splitsWeekly = {
      weekStart: "2026-01-19",
      weekEnd: "2026-01-25",
      balanceAsOf: "2026-01-25",
      newSplitExpenseCount: 1,
      newSplitExpenseTotal: 250,
      settlementCount: 0,
      settlementsPaidByMe: 0,
      settlementsReceivedByMe: 0,
      currentYouOwe: 120,
      currentOwedToYou: 250,
      currentNetBalance: 130,
      peopleOverview: [
        { personId: "a", name: "Alice", netWithMe: 250 },
        { personId: "b", name: "Bob", netWithMe: -120 },
      ],
    };

    render(<SplitsWeeklyReport refDate="2026-01-25" />);
    expect(screen.getByText("Alice")).toBeInTheDocument();
    const owesYou = screen.getByText(/owes you .*250\.00/);
    expect(owesYou.className).toContain("text-actual-700");

    const youOwe = screen.getByText(/you owe .*120\.00/);
    expect(youOwe.className).toContain("text-red-600");
    expect(screen.getByText(/You Owe \(as of 25 Jan 2026\)/i)).toBeInTheDocument();

    mocks.splitsMonthly = {
      month: "2026-01",
      balanceAsOf: "2026-01-31",
      moneyYouOwe: 120,
      moneyOwedToYou: 250,
      netBalance: 130,
      moneyYouFronted: 250,
      moneyFrontedForYou: 120,
      newSplitExpenses: { count: 1, total: 250 },
      settlements: { count: 0, paidByMe: 0, receivedByMe: 0 },
      personBreakdown: [
        { personId: "a", name: "Alice", netWithMe: 250, sharedExpenseCount: 1 },
        { personId: "b", name: "Bob", netWithMe: -120, sharedExpenseCount: 1 },
      ],
      groupBreakdown: [],
      outstandingBalances: [],
      settlementRatePercent: 0,
      previousMonthComparison: {
        previousMonth: "2025-12",
        previousExpenseCount: 0,
        previousExpenseTotal: 0,
        previousSettlementCount: 0,
        previousSettlementTotal: 0,
      },
      debtTrends: [],
      keyInsights: [],
    };
    render(<SplitsMonthlyReport month="2026-01" />);
    expect(screen.getByText(/balances as of 31 Jan 2026/i)).toBeInTheDocument();
  });

  it("displays budgetMonth in IdealWeeklyReport (M15) and handles suppressed early-month projection (M7)", () => {
    mocks.idealWeekly = {
      weekStart: "2026-06-29",
      weekEnd: "2026-07-05",
      budgetMonth: "2026-07",
      idealIncoming: 5000,
      idealOutgoing: 200,
      monthBudgetUsedPercent: 4,
      monthBudgetRemaining: 4800,
      categoryBreakdown: [],
      dailySpending: [],
      highestSpendingDay: null,
      lowestSpendingDay: null,
      highestCategory: null,
      lowestCategory: null,
      mostFrequentCategory: null,
    };
    render(<IdealWeeklyReport refDate="2026-07-01" />);
    expect(screen.getByText("Budget Used (July 2026)")).toBeInTheDocument();
    expect(screen.getByText("Budget Remaining (July 2026)")).toBeInTheDocument();

    mocks.idealMonthly = {
      month: "2026-07",
      overview: {
        totalIncoming: 5000,
        totalOutgoing: 100,
        budgetRemaining: 4900,
        overBudget: false,
        utilizationPercent: 2,
      },
      incomingAnalysis: {
        startingIncoming: 5000,
        additionalIncoming: 0,
        totalIncoming: 5000,
        incomingCount: 0,
        largestIncoming: 0,
        largestIncomingDescription: null,
      },
      overBudgetAnalysis: { overBudget: false, overBudgetAmount: 0, crossedOn: null },
      dailySpending: [],
      weeklySpending: [],
      categoryBreakdown: [],
      subcategoryBreakdown: [],
      spendingFrequency: [],
      highestSpendingDay: null,
      lowestSpendingDay: null,
      burnRate: { usedPercent: 2, elapsedPercent: 6.5, verdict: "not enough data" },
      projection: { projectedMonthEndOutgoing: null, isFullMonthActual: false },
      previousMonthComparison: {
        previousMonth: "2026-06",
        previousIncoming: 0,
        previousOutgoing: 0,
        outgoingDelta: 100,
        outgoingDeltaPercent: null,
      },
      categoryTrends: [],
      keyInsights: [],
    };
    render(<IdealMonthlyReport month="2026-07" />);
    expect(
      screen.getByText(/Hidden early in the month — projection appears from day 4/i),
    ).toBeInTheDocument();
  });

  it("displays balanceAsOf, Outgoing-only payment subtitle, and MTD comparison label in ActualMonthlyReport (M11, M13, M16)", () => {
    mocks.actualMonthly = {
      month: "2026-07",
      balanceAsOf: "2026-07-10",
      cashFlowOverview: { moneyIn: 2000, moneyOut: 250, netCashFlow: 1750, txnCount: 2 },
      incomeAnalysis: { total: 2000, txnCount: 1, largest: 2000, largestDescription: "Salary", byCategory: [] },
      expenseAnalysis: { total: 250, txnCount: 1, largest: 250, largestDescription: "Food", byCategory: [] },
      categoryBreakdown: [],
      accountAnalysis: [
        {
          accountId: "a1",
          name: "Card",
          accountType: "CARD",
          totalInflow: 0,
          totalOutflow: 250,
          netMovement: -250,
          startingBalance: -1000,
          currentBalance: -1250,
        },
      ],
      allStartingBalancesConfigured: true,
      paymentMethodAnalysis: [{ method: "CARD", amount: 250, txnCount: 1 }],
      transactionCount: { total: 2, incoming: 1, outgoing: 1, transfers: 0 },
      dailyCashFlow: [],
      largestTransactions: [],
      previousMonthComparison: {
        previousMonth: "2026-06",
        previousIn: 0,
        previousOut: 100,
        inDelta: 2000,
        outDelta: 150,
        monthToDate: true,
        comparedDays: 10,
      },
      categoryTrends: [],
      cashFlowTrends: [],
      keyInsights: [],
    };
    render(<ActualMonthlyReport month="2026-07" />);
    expect(screen.getByText("Balances as of 10 Jul 2026")).toBeInTheDocument();
    expect(screen.getByText("Month to date (first 10 days)")).toBeInTheDocument();
    const paymentCard = screen.getByText("By payment method").closest("section") ?? document.body;
    expect(paymentCard).toHaveTextContent("Outgoing");
  });
});

describe("AccountFormDialog (M8, M17)", () => {
  it("submits negative starting balance and rejects >12 integer digits (M8, M17)", async () => {
    const onClose = vi.fn();
    render(<AccountFormDialog open={true} onClose={onClose} />);

    fireEvent.change(screen.getByLabelText(/Name/i), { target: { value: "Credit Card" } });
    fireEvent.change(screen.getByLabelText(/Starting balance/i), {
      target: { value: "1000000000000" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Create account" }));
    expect(
      await screen.findByText(/Use up to 12 digits and 2 decimals/i),
    ).toBeInTheDocument();
    expect(mocks.createAccount).not.toHaveBeenCalled();

    fireEvent.change(screen.getByLabelText(/Starting balance/i), {
      target: { value: "-2500.50" },
    });
    fireEvent.click(screen.getByRole("button", { name: "Create account" }));
    await waitFor(() =>
      expect(mocks.createAccount).toHaveBeenCalledWith(
        expect.objectContaining({
          data: {
            name: "Credit Card",
            accountType: "BANK",
            startingBalance: -2500.5,
          },
        }),
      ),
    );
  });
});
