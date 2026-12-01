import { useTranslation } from "react-i18next";

export interface SignupFieldErrors {
  name?: string;
  email?: string;
  password?: string;
  confirmPassword?: string;
}

export interface SignupValidationResult {
  isValid: boolean;
  error: string | null;
  fieldErrors?: SignupFieldErrors;
}

const USERNAME_REGEX = /^[A-Za-z0-9][A-Za-z0-9_.-]{2,63}$/;

export const useSignupFormValidation = () => {
  const { t } = useTranslation();

  const validateSignupForm = (
    email: string,
    password: string,
    confirmPassword: string,
    name?: string,
  ): SignupValidationResult => {
    const fieldErrors: SignupFieldErrors = {};

    // Validate username against pdf_tools RegisterRequest pattern
    if (name !== undefined && name !== null) {
      const trimmed = name.trim();
      if (!trimmed) {
        fieldErrors.name = t("signup.usernameRequired", "Username is required");
      } else if (!USERNAME_REGEX.test(trimmed)) {
        fieldErrors.name = t(
          "signup.invalidUsername",
          "Username must be 3-64 letters, digits, dots, underscores, or hyphens.",
        );
      }
    }

    // Validate email
    const emailRegex = /^[^\s@]+@[^\s@]+\.[^\s@]+$/;
    if (!email.trim()) {
      fieldErrors.email = t("signup.emailRequired", "Email is required");
    } else if (!emailRegex.test(email.trim())) {
      fieldErrors.email = t("signup.invalidEmail", "Invalid email address");
    }

    // Validate password (8-72 UTF-8 bytes for BCrypt)
    if (!password) {
      fieldErrors.password = t(
        "signup.passwordRequired",
        "Password is required",
      );
    } else if (password.length < 8) {
      fieldErrors.password = t(
        "signup.passwordTooShort",
        "Password must be at least 8 characters",
      );
    } else if (new TextEncoder().encode(password).length > 72) {
      fieldErrors.password = t(
        "signup.passwordTooLong",
        "Password must be at most 72 bytes",
      );
    }

    // Validate confirm password
    if (!confirmPassword) {
      fieldErrors.confirmPassword = t(
        "signup.confirmPasswordRequired",
        "Please confirm your password",
      );
    } else if (password !== confirmPassword) {
      fieldErrors.confirmPassword = t(
        "signup.passwordsDoNotMatch",
        "Passwords do not match",
      );
    }

    const hasErrors = Object.keys(fieldErrors).length > 0;

    return {
      isValid: !hasErrors,
      error: null,
      fieldErrors: hasErrors ? fieldErrors : undefined,
    };
  };

  return {
    validateSignupForm,
  };
};
