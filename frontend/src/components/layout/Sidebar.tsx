"use client";

import { useState } from "react";
import Link from "next/link";
import { usePathname } from "next/navigation";
import { cn } from "@/lib/cn";
import { LogOutIcon } from "@/components/icons";
import { AppLogo } from "@/components/ui/AppLogo";
import { ThemeToggle } from "@/components/theme/ThemeToggle";
import { ConfirmDialog } from "@/components/ui/ConfirmDialog";
import {
  isNavItemActive,
  primaryNav,
  secondaryNav,
  type NavItem,
} from "@/components/layout/navConfig";
import { selectUser } from "@/store/slices/authSlice";
import { useAppDispatch, useAppSelector } from "@/store/hooks";
import { logout } from "@/store/slices/authSlice";

const activeClasses: Record<string, string> = {
  neutral:
    "bg-brand-subtle text-brand dark:bg-brand/15 dark:text-slate-100 [&>svg]:text-brand",
  ideal: "bg-ideal-50 text-ideal-700 dark:bg-ideal-500/10 dark:text-ideal-300",
  actual:
    "bg-actual-50 text-actual-700 dark:bg-actual-500/10 dark:text-actual-300",
  splits:
    "bg-splits-50 text-splits-700 dark:bg-splits-500/10 dark:text-splits-300",
};

const idleClasses =
  "text-slate-600 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-slate-100";

function NavLink({ item }: { item: NavItem }) {
  const pathname = usePathname();
  const active = isNavItemActive(pathname, item.href);
  const Icon = item.icon;
  const accent = item.accent ?? "neutral";
  return (
    <Link
      href={item.href}
      className={cn(
        "relative flex items-center gap-3 rounded-xl px-3 py-2.5 text-sm font-medium transition-colors",
        active ? activeClasses[accent] : idleClasses,
        active &&
          "before:absolute before:-left-3 before:top-2 before:bottom-2 before:w-[3px] before:rounded-r-full before:bg-current",
      )}
    >
      <Icon className={cn("size-[18px] shrink-0", !active && "text-current")} />
      {item.label}
    </Link>
  );
}

export function Sidebar() {
  const dispatch = useAppDispatch();
  const user = useAppSelector((s) => selectUser(s.auth));
  const [logoutOpen, setLogoutOpen] = useState(false);

  function handleLogout() {
    setLogoutOpen(false);
    dispatch(logout());
    window.location.replace("/login");
  }

  return (
    <aside className="fixed inset-y-0 left-0 z-40 hidden w-60 flex-col border-r border-slate-200/80 bg-white/70 backdrop-blur-xl lg:flex dark:border-slate-800/80 dark:bg-slate-900/60">
      <div className="px-5 pb-5 pt-6">
        <AppLogo tagline="Ideal · Actual · Splits" />
      </div>

      <nav className="flex-1 space-y-1 overflow-y-auto px-3">
        <p className="px-3 pb-1 pt-3 text-[11px] font-semibold uppercase tracking-wider text-slate-400 dark:text-slate-500">
          Systems
        </p>
        {primaryNav.map((item) => (
          <NavLink key={item.href} item={item} />
        ))}

        <p className="px-3 pb-1 pt-4 text-[11px] font-semibold uppercase tracking-wider text-slate-400 dark:text-slate-500">
          Manage
        </p>
        {secondaryNav.map((item) => (
          <NavLink key={item.href} item={item} />
        ))}
      </nav>

      <div className="p-3">
        <div className="card flex items-center gap-2.5 rounded-xl px-2.5 py-2">
          <div className="flex size-8 shrink-0 items-center justify-center rounded-full bg-gradient-to-br from-brand to-highlight text-xs font-semibold text-brand-ink">
            {(user?.displayName ?? "?").slice(0, 1).toUpperCase()}
          </div>
          <div className="min-w-0 flex-1">
            <p className="truncate text-sm font-medium text-slate-800 dark:text-slate-200">
              {user?.displayName ?? "…"}
            </p>
            <p className="truncate text-xs text-slate-400 dark:text-slate-500">
              {user?.email}
            </p>
          </div>
          <ThemeToggle />
          <button
            onClick={() => setLogoutOpen(true)}
            title="Log out"
            aria-label="Log out"
            className="rounded-lg p-1.5 text-slate-400 transition-colors hover:bg-red-50 hover:text-red-600 cursor-pointer dark:hover:bg-red-500/10 dark:hover:text-red-400"
          >
            <LogOutIcon className="size-4" />
          </button>
        </div>
      </div>

      <ConfirmDialog
        open={logoutOpen}
        onClose={() => setLogoutOpen(false)}
        onConfirm={handleLogout}
        title="Log out"
        message="Are you sure you want to log out of Expense Tracker?"
        confirmLabel="Log out"
      />
    </aside>
  );
}
