import React from "react";
import AuthPresentation from "@editor/auth/ui/AuthPresentation";

interface AuthLayoutProps {
  children: React.ReactNode;
}

/**
 * Editor login layout. The card shell lives in shared so the portal renders
 * the identical screen.
 */
export default function AuthLayout({ children }: AuthLayoutProps) {
  return (
    <div className="auth-page-stage">
      <AuthPresentation>{children}</AuthPresentation>
    </div>
  );
}
