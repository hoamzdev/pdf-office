import { Icon } from "@editor/ui/Icon";
import "@editor/components/shared/BrandMark.css";

interface BrandMarkProps {
  /** Height of the mark (CSS length). */
  height?: string;
  className?: string;
}

/**
 * The HVH PDF logo mark, rendered inline (not as an <img>) so its two-tone
 * blocky HVH layers can animate independently. See BrandMark.css for hover
 * and working drift styles.
 */
export function BrandMark({ height = "1.6rem", className }: BrandMarkProps) {
  return (
    <Icon
      name="hvh-mark"
      size={height}
      className={`sui-brandmark${className ? ` ${className}` : ""}`}
      title="HVH PDF"
    />
  );
}
