import React from "react";
import AuthPresentation from "@editor/auth/ui/AuthPresentation";

interface DesktopAuthLayoutProps {
  children: React.ReactNode;
}

export const DesktopAuthLayout: React.FC<DesktopAuthLayoutProps> = ({
  children,
}) => {
  return <div className="auth-page-stage"><AuthPresentation>{children}</AuthPresentation></div>;
};
