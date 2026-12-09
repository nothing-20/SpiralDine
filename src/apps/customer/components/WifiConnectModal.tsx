import React, { useEffect, useState } from 'react';
import QRCode from 'qrcode';
import { Check, Copy, Eye, EyeOff, Wifi, X } from 'lucide-react';
import toast from 'react-hot-toast';
import { buildWifiQrPayload } from '../../../shared/domain/playzone/types';

interface WifiConnectModalProps {
  isOpen: boolean;
  onClose: () => void;
  restaurantName?: string;
  ssid: string;
  password: string;
  security: 'WPA' | 'nopass';
}

export const WifiConnectModal: React.FC<WifiConnectModalProps> = ({
  isOpen,
  onClose,
  restaurantName,
  ssid,
  password,
  security,
}) => {
  const [qrUrl, setQrUrl] = useState('');
  const [showPassword, setShowPassword] = useState(true);
  const [copied, setCopied] = useState(false);

  useEffect(() => {
    if (!isOpen || !ssid) return;
    let active = true;
    const payload = buildWifiQrPayload(ssid, password, security);
    QRCode.toDataURL(payload, {
      width: 220,
      margin: 1,
      color: { dark: '#111827', light: '#FFFFFF' },
    })
      .then((url) => {
        if (active) setQrUrl(url);
      })
      .catch(() => {});
    return () => {
      active = false;
    };
  }, [isOpen, ssid, password, security]);

  if (!isOpen) return null;

  const handleCopy = async () => {
    const valueToCopy = security === 'nopass' || !password ? ssid : password;
    try {
      await navigator.clipboard.writeText(valueToCopy);
      setCopied(true);
      toast.success(password ? 'Wi-Fi password copied!' : 'Network name copied!');
      setTimeout(() => setCopied(false), 2000);
    } catch {
      toast.error('Please select and copy manually.');
    }
  };

  return (
    <div
      className="fixed inset-0 z-[90] bg-black/65 backdrop-blur-sm flex items-end sm:items-center justify-center p-0 sm:p-4"
      onClick={onClose}
    >
      <div
        onClick={(e) => e.stopPropagation()}
        className="bg-white border border-[#E5E7EB] w-full sm:max-w-sm rounded-t-3xl sm:rounded-3xl p-5 space-y-4 shadow-2xl text-left"
      >
        <div className="flex items-center justify-between">
          <div className="flex items-center gap-2.5">
            <div className="w-9 h-9 rounded-xl bg-sky-50 border border-sky-200 text-sky-600 flex items-center justify-center">
              <Wifi className="w-5 h-5" />
            </div>
            <div>
              <h3 className="text-sm font-black text-[#111827]">Free Guest Wi-Fi</h3>
              <p className="text-[11px] text-[#6B7280]">{restaurantName || 'Dining Hall Network'}</p>
            </div>
          </div>
          <button
            type="button"
            onClick={onClose}
            className="w-8 h-8 rounded-xl bg-[#FAF8F5] text-[#6B7280] hover:text-[#111827] flex items-center justify-center cursor-pointer"
            aria-label="Close Wi-Fi details"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        <div className="bg-[#FAF8F5] border border-[#E5E7EB] rounded-2xl p-3.5 space-y-2.5">
          <div>
            <span className="text-[10px] font-bold uppercase text-[#6B7280] block">Network Name (SSID)</span>
            <div className="flex items-center justify-between gap-2 mt-0.5">
              <span className="text-sm font-extrabold text-[#111827] select-all break-all">{ssid}</span>
              <button
                type="button"
                onClick={() => {
                  navigator.clipboard?.writeText(ssid).then(
                    () => toast.success('Network name copied!'),
                    () => toast.error('Please copy network name manually.')
                  );
                }}
                className="px-2 py-1 rounded-lg bg-white border border-[#E5E7EB] text-[10px] font-bold text-[#6B7280] hover:text-[#111827] flex items-center gap-1 shrink-0 cursor-pointer"
                aria-label="Copy Wi-Fi network name"
              >
                <Copy className="w-3 h-3" />
                <span>Copy SSID</span>
              </button>
            </div>
          </div>

          <div className="pt-2 border-t border-[#E5E7EB]">
            <span className="text-[10px] font-bold uppercase text-[#6B7280] block">Password</span>
            {security === 'nopass' || !password ? (
              <span className="text-xs font-bold text-emerald-700">Open Network (No Password Required)</span>
            ) : (
              <div className="flex items-center justify-between gap-2 mt-0.5">
                <span className="text-sm font-mono font-black text-[#111827] select-all break-all">
                  {showPassword ? password : '••••••••••••'}
                </span>
                <div className="flex items-center gap-1 shrink-0">
                  <button
                    type="button"
                    onClick={() => setShowPassword((s) => !s)}
                    className="p-1.5 rounded-lg bg-white border border-[#E5E7EB] text-[#6B7280] hover:text-[#111827] cursor-pointer"
                    aria-label={showPassword ? 'Hide password' : 'Show password'}
                  >
                    {showPassword ? <EyeOff className="w-3.5 h-3.5" /> : <Eye className="w-3.5 h-3.5" />}
                  </button>
                  <button
                    type="button"
                    onClick={handleCopy}
                    className="px-2.5 py-1.5 rounded-lg bg-[#16A34A] hover:bg-[#166534] text-white text-xs font-bold flex items-center gap-1 cursor-pointer"
                  >
                    {copied ? <Check className="w-3.5 h-3.5" /> : <Copy className="w-3.5 h-3.5" />}
                    <span>{copied ? 'Copied' : 'Copy Password'}</span>
                  </button>
                </div>
              </div>
            )}
          </div>
        </div>

        {qrUrl && (
          <div className="text-center space-y-1.5 pt-1">
            <img
              src={qrUrl}
              alt={`Wi-Fi QR Code for ${ssid}`}
              className="w-40 h-40 mx-auto rounded-2xl border border-[#E5E7EB] p-1.5 bg-white"
            />
            <p className="text-[11px] text-[#6B7280] font-medium">
              Scan with another phone's camera to auto-join this Wi-Fi.
            </p>
          </div>
        )}
      </div>
    </div>
  );
};

export default WifiConnectModal;
