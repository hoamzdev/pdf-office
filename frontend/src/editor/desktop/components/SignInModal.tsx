import { useEffect, useState } from "react";
import { Modal } from "@mantine/core";
import { SetupWizard } from "@editor/components/SetupWizard";
import { OPEN_SIGN_IN_EVENT } from "@editor/constants/signInEvents";
import { Z_INDEX_SIGN_IN_MODAL } from "@editor/styles/zIndex";

export function SignInModal() {
  const [opened, setOpened] = useState(false);
  const [locked, setLocked] = useState(false);

  useEffect(() => {
    const handler = (e: Event) => {
      const detail = (e as CustomEvent).detail;
      setLocked(detail?.locked === true);
      setOpened(true);
    };
    window.addEventListener(OPEN_SIGN_IN_EVENT, handler);
    return () => window.removeEventListener(OPEN_SIGN_IN_EVENT, handler);
  }, []);

  if (!opened) return null;

  return (
    <Modal
      opened={opened}
      onClose={() => {
        if (!locked) setOpened(false);
      }}
      size={1040}
      yOffset="1rem"
      centered
      withCloseButton={!locked}
      closeOnClickOutside={!locked}
      closeOnEscape={!locked}
      padding={0}
      radius="lg"
      zIndex={Z_INDEX_SIGN_IN_MODAL}
      styles={{
        content: {
          maxHeight: "calc(100dvh - 2rem)",
          overflowY: "auto",
          overflowX: "hidden",
          overscrollBehaviorY: "contain",
        },
      }}
    >
      <SetupWizard
        noLayout
        selfHostedOnly
        onClose={locked ? undefined : () => setOpened(false)}
        onComplete={() => {
          setOpened(false);
          // No reload needed — AppProviders remounts the SaaS provider tree via
          // connectionModeService subscription when mode changes.
        }}
      />
    </Modal>
  );
}
