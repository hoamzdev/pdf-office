import type { ReactNode } from "react";
import { Icon } from "@editor/ui/Icon";
import "@editor/auth/ui/authPresentation.css";

export default function AuthPresentation({ children }: { children: ReactNode }) {
  return (
    <div className="auth-presentation">
      <div className="auth-presentation__form">{children}</div>
      <aside className="auth-presentation__story">
        <span className="auth-presentation__eyebrow">HVH PDF / WORKSPACE</span>
        <h2>Tài liệu gọn gàng.<br />Công việc nhẹ nhàng.</h2>
        <p>Mở, chỉnh sửa và quản lý PDF trong một không gian. Kết nối Google Drive để tiếp tục công việc ở bất cứ đâu.</p>
        <div className="auth-presentation__art" aria-hidden="true">
          <div className="auth-presentation__orbit" />
          <div className="auth-presentation__document">
            <span className="auth-presentation__file-icon"><Icon name="file-text" size={30} /></span>
            <strong>Ý tưởng lớn tiếp theo</strong>
            <span className="auth-presentation__line" /><span className="auth-presentation__line" /><span className="auth-presentation__line" />
            <div className="auth-presentation__chart"><i /><i /><i /><i /><i /></div>
            <span className="auth-presentation__file-type">PDF DOCUMENT</span>
          </div>
          <div className="auth-presentation__badge"><Icon name="check" size={20} /> Sẵn sàng cho công việc</div>
          <div className="auth-presentation__floating"><Icon name="folder" size={28} /></div>
        </div>
        <span className="auth-presentation__caption">Ít thao tác hơn. Nhiều thời gian hơn cho điều quan trọng.</span>
      </aside>
    </div>
  );
}
