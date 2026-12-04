import Login from "@editor/auth/ui/WebAccountAccessPage";

/** Both entry routes use the same account form as the desktop app. */
export default function Signup() {
  return <Login initialMode="register" />;
}
