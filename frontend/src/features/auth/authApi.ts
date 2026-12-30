import { apiSlice } from "@/store/api/apiSlice";
import type {
  AuthResponse,
  ForgotPasswordRequest,
  GoogleAuthResponse,
  GoogleLoginRequest,
  LoginRequest,
  MessageResponse,
  RegisterRequest,
  ResetPasswordRequest,
  UserResponse,
} from "@/types/api";

export const authApi = apiSlice.injectEndpoints({
  endpoints: (build) => ({
    register: build.mutation<AuthResponse, RegisterRequest>({
      query: (body) => ({ url: "auth/register", method: "POST", body }),
      invalidatesTags: ["User"],
    }),
    login: build.mutation<AuthResponse, LoginRequest>({
      query: (body) => ({ url: "auth/login", method: "POST", body }),
      invalidatesTags: ["User"],
    }),
    googleLogin: build.mutation<GoogleAuthResponse, GoogleLoginRequest>({
      query: (body) => ({ url: "auth/google", method: "POST", body }),
      invalidatesTags: ["User"],
    }),
    forgotPassword: build.mutation<MessageResponse, ForgotPasswordRequest>({
      query: (body) => ({ url: "auth/forgot-password", method: "POST", body }),
    }),
    resetPassword: build.mutation<MessageResponse, ResetPasswordRequest>({
      query: (body) => ({ url: "auth/reset-password", method: "POST", body }),
    }),
    me: build.query<UserResponse, void>({
      query: () => "auth/me",
      providesTags: ["User"],
    }),
    updateTimezone: build.mutation<UserResponse, { timezone: string }>({
      query: (body) => ({ url: "auth/me/timezone", method: "PUT", body }),
      invalidatesTags: [
        "User",
        "Dashboard",
        "Reports",
        "Comparison",
        "Accounts",
        "IdealSummary",
        "IdealTransactions",
        "ActualTransactions",
        "SplitExpenses",
        "Settlements",
        "Recurring",
      ],
    }),
    deleteUserAccount: build.mutation<void, void>({
      query: () => ({ url: "auth/me", method: "DELETE" }),
    }),
  }),
});

export const {
  useRegisterMutation,
  useLoginMutation,
  useGoogleLoginMutation,
  useForgotPasswordMutation,
  useResetPasswordMutation,
  useMeQuery,
  useUpdateTimezoneMutation,
  useDeleteUserAccountMutation,
} = authApi;
