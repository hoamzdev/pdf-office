import { BaseParameters } from "@editor/types/parameters";
import {
  useBaseParameters,
  BaseParametersHook,
} from "@editor/hooks/tools/shared/useBaseParameters";

export interface PermissionsParameters extends BaseParameters {
  ownerPassword?: string;
  password?: string;
  preventAssembly: boolean;
  preventExtractContent: boolean;
  preventExtractForAccessibility: boolean;
  preventFillInForm: boolean;
  preventModify: boolean;
  preventModifyAnnotations: boolean;
  preventPrinting: boolean;
  preventPrintingFaithful: boolean;
}

export const defaultParameters: PermissionsParameters = {
  preventAssembly: false,
  preventExtractContent: false,
  preventExtractForAccessibility: false,
  preventFillInForm: false,
  preventModify: false,
  preventModifyAnnotations: false,
  preventPrinting: false,
  preventPrintingFaithful: false,
};

export type PermissionsParametersHook =
  BaseParametersHook<PermissionsParameters>;

/**
 * Whether these permissions are complete enough to run.
 * Every field is a boolean with a default, so today any combination is a valid request.
 */
export function validatePermissionsParameters(
  _params: PermissionsParameters,
): boolean {
  return true;
}

export const usePermissionsParameters = (): PermissionsParametersHook => {
  return useBaseParameters({
    defaultParameters,
    endpointName: "add-password", // Change Permissions is a fake endpoint for the Add Password tool
    validateFn: validatePermissionsParameters,
  });
};
