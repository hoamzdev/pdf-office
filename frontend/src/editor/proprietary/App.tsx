import { Suspense, lazy } from "react";
import { Routes, Route } from "react-router-dom";
import { AppProviders } from "@editor/components/AppProviders";
import { PlatformProviders } from "@editor/components/PlatformProviders";
import { AppLayout } from "@editor/components/AppLayout";
import { LoadingFallback } from "@editor/components/shared/LoadingFallback";
import { AppFrame } from "@editor/components/layout/AppFrame";
import { NoAppChrome } from "@editor/components/layout/NoAppChrome";

const Landing = lazy(() => import("@editor/routes/Landing"));
const Login = lazy(() => import("@editor/routes/Login"));
const Signup = lazy(() => import("@editor/routes/Signup"));
const AuthCallback = lazy(() => import("@editor/routes/AuthCallback"));
const Onboarding = lazy(
  () => import("@editor/components/onboarding/Onboarding"),
);

// Import global styles
import "@editor/styles/tailwind.css";
import "@editor/styles/cookieconsent.css";
import "@editor/styles/index.css";
import "@editor/auth/ui/auth-theme.css";

// Import file ID debugging helpers (development only)
import "@editor/utils/fileIdSafety";

function MainRoutes() {
  return (
    <Routes>
      {/* Auth routes: no quick-nav rail over login/signup/oauth callback */}
      <Route element={<NoAppChrome />}>
        <Route path="/login" element={<Login />} />
        <Route path="/signup" element={<Signup />} />
        <Route path="/auth/callback" element={<AuthCallback />} />
      </Route>
      {/* The editor and its tool routes - Landing enforces authentication */}
      <Route path="/*" element={<Landing />} />
    </Routes>
  );
}

function MainApp() {
  return (
    <AppProviders>
      <AppLayout>
        <MainRoutes />
        <Onboarding />
      </AppLayout>
    </AppProviders>
  );
}

export default function App() {
  return (
    <Suspense fallback={<LoadingFallback />}>
      <Routes>
        <Route
          element={
            <PlatformProviders>
              <AppFrame />
            </PlatformProviders>
          }
        >
          <Route path="*" element={<MainApp />} />
        </Route>
      </Routes>
    </Suspense>
  );
}
