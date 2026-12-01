import {
  AppProviders as CoreAppProviders,
  AppProvidersProps,
} from "@editor-core/components/AppProviders";

export function AppProviders({ children }: AppProvidersProps) {
  return <CoreAppProviders>{children}</CoreAppProviders>;
}
