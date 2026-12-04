import React from 'react';
import spiralDineLogo from '../../../assets/spiraldine-logo.png';

interface SpiralDineLogoProps {
  alt?: string;
  className?: string;
}

/**
 * Official SpiralDine "SD" brand emblem image with clean rounded framing
 * and light ivory surface preservation in both Light and Dark mode.
 */
export const SpiralDineLogo: React.FC<SpiralDineLogoProps> = ({
  alt = 'SpiralDine Logo',
  className = 'w-10 h-10 rounded-xl',
}) => {
  return (
    <img
      src={spiralDineLogo}
      alt={alt}
      className={`object-cover bg-[#F8F3ED] no-dark-surface border border-[#E8DED6] dark:border-[#334155] shadow-xs shrink-0 ${className}`}
    />
  );
};

export default SpiralDineLogo;
