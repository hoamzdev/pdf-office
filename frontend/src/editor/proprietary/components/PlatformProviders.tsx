import {
  PlatformProviders as CorePlatformProviders,
  PlatformProvidersProps,
} from "@editor-core/components/PlatformProviders";
import { AuthProvider } from "@editor/auth/UseSession";

export type { PlatformProvidersProps };

export function PlatformProviders({
  children,
  appConfigRetryOptions,
  appConfigProviderProps,
}: PlatformProvidersProps) {
  return (
    <AuthProvider>
      <CorePlatformProviders
        appConfigRetryOptions={appConfigRetryOptions}
        appConfigProviderProps={appConfigProviderProps}
      >
        {children}
      </CorePlatformProviders>
    </AuthProvider>
  );
}
