import React, { useEffect, useState, useMemo } from 'react';
import { 
  collection, 
  onSnapshot, 
  query, 
  doc, 
  updateDoc, 
  addDoc, 
  getDoc,
  where,
  orderBy
} from 'firebase/firestore';
import { db } from '../../../config/firebase';
import { useAuth } from '../../../context/AuthContext';
import { IOrder, IOrderItem, ITable, IPaymentBreakdown, TPaymentStatus, IShiftReport } from '../../../types';
import { formatPrice, formatTimestamp, getElapsedMinutes, formatAddress } from '../../../utils/format';
import { renderReceiptPngBlob } from '../../../utils/receiptImage';
import { useCurrency } from '../../../context/CurrencyContext';
import { logEvent } from '../../../services/eventEngine';
import { billingService } from '../../../shared/services/billingService';
import { emailService } from '../../../services/email/emailService';
import CanonicalBillModal from '../../../shared/ui/billing/CanonicalBillModal';
import QRCode from 'qrcode';

// UI Kit components
import Card from '../../../components/ui/Card/Card';
import Badge from '../../../components/ui/Badge/Badge';
import Button from '../../../components/ui/Button/Button';
import Modal from '../../../components/ui/Modal/Modal';
import Dialog from '../../../components/ui/Dialog/Dialog';
import LoadingSpinner from '../../../components/ui/LoadingSpinner/LoadingSpinner';
import Tabs from '../../../components/ui/Tabs/Tabs';
import SearchBar from '../../../components/ui/SearchBar/SearchBar';
import Input from '../../../components/ui/Input/Input';
import Select from '../../../components/ui/Select/Select';

// Hot Toast notifications
import toast from 'react-hot-toast';
import { 
  DollarSign, 
  TrendingUp, 
  Clock, 
  CreditCard, 
  Wallet, 
  Smartphone, 
  Receipt, 
  Plus, 
  Minus, 
  Trash2, 
  Printer, 
  FileText, 
  RefreshCcw, 
  CheckCircle,
  Eye,
  Gift,
  Play,
  Pause,
  FolderOpen,
  Sparkles,
  Lock
} from 'lucide-react';

export const OwnerBilling: React.FC = () => {
  const { user } = useAuth();
  const { currencySymbol } = useCurrency();
  const [activeTab, setActiveTab] = useState('billing_queue');
  const [isLoading, setIsLoading] = useState(true);

  // Core data states
  const [orders, setOrders] = useState<IOrder[]>([]);
  const [tables, setTables] = useState<ITable[]>([]);
  const [tenantSettings, setTenantSettings] = useState<any>(null);
  const [transactions, setTransactions] = useState<any[]>([]);
  const [refunds, setRefunds] = useState<any[]>([]);
  
  // v1.1 Cash Drawer & Shift Closing states
  const [shifts, setShifts] = useState<IShiftReport[]>([]);
  const [activeShift, setActiveShift] = useState<IShiftReport | null>(null);
  const [isOpeningShiftOpen, setIsOpeningShiftOpen] = useState(false);
  const [isClosingShiftOpen, setIsClosingShiftOpen] = useState(false);
  const [openingCashInput, setOpeningCashInput] = useState('');
  const [actualClosingCashInput, setActualClosingCashInput] = useState('');
  const [selectedShiftReport, setSelectedShiftReport] = useState<IShiftReport | null>(null);

  // v1.1 Held Bills & Voids states
  const [isHoldBillOpen, setIsHoldBillOpen] = useState(false);
  const [holdReason, setHoldReason] = useState('Customer Ordering More');
  const [customHoldReason, setCustomHoldReason] = useState('');
  
  // v1.1 Complimentary Item states
  const [isComplimentaryModalOpen, setIsComplimentaryModalOpen] = useState(false);
  const [complimentaryItemTarget, setComplimentaryItemTarget] = useState<IOrderItem | null>(null);
  const [complimentaryReason, setComplimentaryReason] = useState('');
  
  // v1.1 Reprint modal state
  const [isReprintModalOpen, setIsReprintModalOpen] = useState(false);
  const [reprintReason, setReprintReason] = useState('');

  // Email Invoice modal state
  const [isEmailInvoiceOpen, setIsEmailInvoiceOpen] = useState(false);
  const [invoiceEmailTarget, setInvoiceEmailTarget] = useState('');
  const [isSendingInvoiceEmail, setIsSendingInvoiceEmail] = useState(false);
  const [invoiceQrDataUrl, setInvoiceQrDataUrl] = useState('');

  // Selection states for drawers/workspaces
  const [selectedOrder, setSelectedOrder] = useState<IOrder | null>(null);
  const [viewingOrderDetails, setViewingOrderDetails] = useState<IOrder | null>(null);
  const [isCheckoutOpen, setIsCheckoutOpen] = useState(false);
  const [isInvoicePreviewOpen, setIsInvoicePreviewOpen] = useState(false);
  const [isRefundModalOpen, setIsRefundModalOpen] = useState(false);
  
  // Canonical Authoritative Bill Modal states
  const [canonicalBillOrder, setCanonicalBillOrder] = useState<IOrder | null>(null);
  const [isCanonicalBillOpen, setIsCanonicalBillOpen] = useState(false);
  
  // Refund Flow states
  const [refundTargetOrder, setRefundTargetOrder] = useState<IOrder | null>(null);
  const [refundType, setRefundType] = useState<'full' | 'partial' | 'void'>('full');
  const [refundAmountInput, setRefundAmountInput] = useState('');
  const [refundReason, setRefundReason] = useState('');
  const [isRefunding, setIsRefunding] = useState(false);

  // Search queries
  const [searchQuery, setSearchQuery] = useState('');

  // Discount states
  const [discountType, setDiscountType] = useState<'percentage' | 'fixed' | 'coupon' | 'manager' | 'staff'>('percentage');
  const [discountPercent, setDiscountPercent] = useState<number>(0);
  const [discountFixed, setDiscountFixed] = useState<number>(0);
  const [couponCode, setCouponCode] = useState('');
  const [managerDiscountApproved, setManagerDiscountApproved] = useState(false);
  const [managerPin, setManagerPin] = useState('');
  const [isPinModalOpen, setIsPinModalOpen] = useState(false);
  const [pendingDiscountValue, setPendingDiscountValue] = useState<number>(0);
  const [pendingDiscountType, setPendingDiscountType] = useState<any>(null);

  // Mixed Payment state
  const [paymentMode, setPaymentMode] = useState<'cash' | 'upi' | 'card' | 'wallet' | 'mixed'>('cash');
  const [cashAmount, setCashAmount] = useState('');
  const [upiAmount, setUpiAmount] = useState('');
  const [cardAmount, setCardAmount] = useState('');
  const [walletAmount, setWalletAmount] = useState('');

  // Configurable values
  const taxRate = tenantSettings?.taxPercent ?? 5;
  const serviceChargeRate = tenantSettings?.serviceCharge ?? 5;

  const isAuthorizedOwner = user?.role === 'owner' || user?.role === 'admin';

  useEffect(() => {
    if (!user?.tenantId) return;

    setIsLoading(true);

    const tenantRef = doc(db, 'tenants', user.tenantId);
    getDoc(tenantRef).then((snap) => {
      if (snap.exists()) {
        setTenantSettings(snap.data());
      }
    });

    const tablesRef = collection(db, 'restaurants', user.tenantId, 'tables');
    const unsubTables = onSnapshot(tablesRef, (snap) => {
      const list: ITable[] = [];
      snap.forEach((d) => {
        const data = d.data();
        if (data.isArchived === true || data.archived === true || data.isActive === false) return;
        list.push({ id: d.id, ...(data as any) } as ITable);
      });
      setTables(list);
    });

    const ordersRef = collection(db, 'restaurants', user.tenantId, 'orders');
    const unsubOrders = onSnapshot(ordersRef, (snap) => {
      const list: IOrder[] = [];
      snap.forEach((d) => list.push({ orderId: d.id, id: d.id, ...(d.data() as any) } as IOrder));
      setOrders(list);
      setIsLoading(false);
    });

    const transRef = collection(db, 'restaurants', user.tenantId, 'transactions');
    const unsubTrans = onSnapshot(transRef, (snap) => {
      const list: any[] = [];
      snap.forEach((d) => list.push({ id: d.id, ...(d.data() as any) }));
      setTransactions(list.sort((a, b) => {
        const tA = a.createdAt ? new Date(a.createdAt).getTime() : 0;
        const tB = b.createdAt ? new Date(b.createdAt).getTime() : 0;
        return isNaN(tA) || isNaN(tB) ? 0 : tB - tA;
      }));
    });

    const refundsRef = collection(db, 'restaurants', user.tenantId, 'refunds');
    const unsubRefunds = onSnapshot(refundsRef, (snap) => {
      const list: any[] = [];
      snap.forEach((d) => list.push({ id: d.id, ...(d.data() as any) }));
      setRefunds(list.sort((a, b) => {
        const rA = a.refundedAt ? new Date(a.refundedAt).getTime() : 0;
        const rB = b.refundedAt ? new Date(b.refundedAt).getTime() : 0;
        return isNaN(rA) || isNaN(rB) ? 0 : rB - rA;
      }));
    });

    const shiftsRef = collection(db, 'restaurants', user.tenantId, 'shifts');
    const unsubShifts = onSnapshot(shiftsRef, (snap) => {
      const list: IShiftReport[] = [];
      snap.forEach((d) => {
        list.push({ id: d.id, ...d.data() } as IShiftReport);
      });
      const sortedShifts = list.sort((a, b) => {
        const sA = a.openingTime ? new Date(a.openingTime).getTime() : 0;
        const sB = b.openingTime ? new Date(b.openingTime).getTime() : 0;
        return isNaN(sA) || isNaN(sB) ? 0 : sB - sA;
      });
      setShifts(sortedShifts);

      const openShift = sortedShifts.find(s => s.status === 'open');
      setActiveShift(openShift || null);
    });

    return () => {
      unsubTables();
      unsubOrders();
      unsubTrans();
      unsubRefunds();
      unsubShifts();
    };
  }, [user]);

  const pendingBillingQueue = useMemo(() => {
    const queueList: Array<{
      id: string;
      tableNumber: string;
      orderId: string;
      order: IOrder;
      waiterName: string;
      elapsedMinutes: number;
      reason: string;
      total: number;
    }> = [];

    const processedOrderIds = new Set<string>();

    // 1. Tables with status bill_requested
    tables.filter(t => t.status === 'bill_requested').forEach(table => {
      const activeOrder = orders.find(o => 
        o.orderId === table.activeOrderId || 
        o.orderId === table.currentOrderId || 
        String(o.tableNumber) === String(table.number)
      );
      if (activeOrder) {
        processedOrderIds.add(activeOrder.orderId);
        const elapsed = table.billRequestedAt ? getElapsedMinutes(table.billRequestedAt) : getElapsedMinutes(activeOrder.createdAt);
        queueList.push({
          id: table.id || `tbl-${table.number}`,
          tableNumber: String(table.number),
          orderId: activeOrder.orderId,
          order: activeOrder,
          waiterName: table.assignedWaiterName || activeOrder.waiterName || 'Not Assigned',
          elapsedMinutes: elapsed,
          reason: 'Bill Requested',
          total: activeOrder.total || 0
        });
      }
    });

    // 2. Orders with DINING_COMPLETED or BILL_REQUESTED that are unpaid
    orders.forEach(o => {
      if (processedOrderIds.has(o.orderId)) return;
      if (o.status === 'CANCELLED' || o.status === 'COMPLETED') return;
      const isPaid = (o.paymentStatus || '').toLowerCase() === 'paid';
      if (isPaid) return;

      const st = (o.status || '').toUpperCase();
      if (st === 'DINING_COMPLETED' || st === 'BILL_REQUESTED' || o.billRequestedAt) {
        processedOrderIds.add(o.orderId);
        const elapsed = o.diningCompletedAt 
          ? getElapsedMinutes(o.diningCompletedAt) 
          : (o.billRequestedAt ? getElapsedMinutes(o.billRequestedAt) : getElapsedMinutes(o.createdAt));
        const matchedTable = tables.find(t => String(t.number) === String(o.tableNumber));
        queueList.push({
          id: matchedTable?.id || `ord-${o.orderId}`,
          tableNumber: String(o.tableNumber || 'Walk-in'),
          orderId: o.orderId,
          order: o,
          waiterName: matchedTable?.assignedWaiterName || o.waiterName || 'Not Assigned',
          elapsedMinutes: elapsed,
          reason: st === 'DINING_COMPLETED' ? 'Dining Completed' : 'Bill Requested',
          total: o.total || 0
        });
      }
    });

    return queueList;
  }, [tables, orders]);

  const openBillsOrders = useMemo(() => {
    return orders.filter(o => 
      o.status !== 'CANCELLED' && 
      o.status !== 'COMPLETED' && 
      o.paymentStatus !== 'paid' && 
      o.paymentStatus !== 'refunded' &&
      !o.isHeld
    );
  }, [orders]);

  const heldBillsOrders = useMemo(() => {
    return orders.filter(o => o.isHeld);
  }, [orders]);

  const paidBillsOrders = useMemo(() => {
    return orders.filter(o => 
      o.paymentStatus === 'paid' || 
      o.status === 'COMPLETED'
    ).sort((a, b) => {
      const dA = a.createdAt ? new Date(a.createdAt).getTime() : 0;
      const dB = b.createdAt ? new Date(b.createdAt).getTime() : 0;
      return isNaN(dA) || isNaN(dB) ? 0 : dB - dA;
    });
  }, [orders]);

  const shiftCalculations = useMemo(() => {
    if (!activeShift) return {
      cashSales: 0, upiSales: 0, cardSales: 0, walletSales: 0,
      totalRefunds: 0, totalDiscounts: 0, totalComplimentaryValue: 0, expectedClosingCash: 0
    };

    const openingTime = new Date(activeShift.openingTime).getTime();

    const shiftTransactions = transactions.filter(t => new Date(t.createdAt).getTime() >= openingTime);
    const shiftRefunds = refunds.filter(r => new Date(r.refundedAt).getTime() >= openingTime);

    let cash = 0, upi = 0, card = 0, wallet = 0;
    let discounts = 0, complimentary = 0;

    shiftTransactions.forEach(t => {
      const m = t.paymentMethods || {};
      cash += m.cash || 0;
      upi += m.upi || 0;
      card += m.card || 0;
      wallet += m.wallet || 0;
      discounts += t.discount || 0;

      const items = t.items || [];
      items.forEach((it: IOrderItem) => {
        if (it.isComplimentary) {
          complimentary += (it.pricePerUnit * it.count);
        }
      });
    });

    let totalRefundAmt = 0;
    let cashRefundAmt = 0;
    shiftRefunds.forEach(r => {
      totalRefundAmt += r.refundAmount || 0;
      if (r.paymentMethod === 'cash' || r.paymentMethod === 'original') {
        cashRefundAmt += r.refundAmount || 0;
      }
    });

    const expectedCash = (activeShift.openingCash) + cash - cashRefundAmt;

    return {
      cashSales: cash,
      upiSales: upi,
      cardSales: card,
      walletSales: wallet,
      totalRefunds: totalRefundAmt,
      totalDiscounts: discounts,
      totalComplimentaryValue: complimentary,
      expectedClosingCash: expectedCash
    };
  }, [activeShift, transactions, refunds]);

  const stats = useMemo(() => {
    const today = new Date().toDateString();
    const todayPaidOrders = orders.filter(o => {
      const orderDate = new Date(o.createdAt).toDateString();
      const isPaid = o.paymentStatus === 'paid' || o.status === 'COMPLETED';
      return isPaid && orderDate === today;
    });

    const todayRev = todayPaidOrders.reduce((sum, o) => sum + (o.total || 0), 0);
    const todayTax = todayPaidOrders.reduce((sum, o) => sum + (o.tax || 0), 0);
    const todayDiscount = todayPaidOrders.reduce((sum, o) => sum + (o.discount || 0), 0);
    const avgValue = todayPaidOrders.length > 0 ? todayRev / todayPaidOrders.length : 0;

    return {
      revenue: todayRev,
      tax: todayTax,
      discount: todayDiscount,
      avgBill: avgValue,
      queueCount: pendingBillingQueue.length + heldBillsOrders.length,
      paidCount: todayPaidOrders.length
    };
  }, [orders, pendingBillingQueue, heldBillsOrders]);

  const tabsList = [
    { id: 'billing_queue', label: `Queue (${pendingBillingQueue.length + heldBillsOrders.length})`, icon: Clock },
    { id: 'open_bills', label: 'Open Bills', icon: Sparkles },
    { id: 'paid_bills', label: 'Paid Bills', icon: CheckCircle },
    { id: 'refunds', label: 'Refunds', icon: RefreshCcw },
    { id: 'transactions', label: 'Transactions', icon: Receipt },
    { id: 'shift_reports', label: 'Shift Reports', icon: FolderOpen },
    { id: 'sales_summary', label: 'Sales Summary', icon: TrendingUp }
  ];

  const formatVal = (valInCents: number) => {
    return formatPrice(valInCents, currencySymbol);
  };

  const orderSubtotal = useMemo(() => {
    if (!selectedOrder) return 0;
    return selectedOrder.items.reduce((sum, item) => {
      if (item.isComplimentary) return sum;
      return sum + (item.pricePerUnit * item.count);
    }, 0);
  }, [selectedOrder]);

  const complimentaryValueTotal = useMemo(() => {
    if (!selectedOrder) return 0;
    return selectedOrder.items.reduce((sum, item) => {
      if (item.isComplimentary) {
        return sum + (item.pricePerUnit * item.count);
      }
      return sum;
    }, 0);
  }, [selectedOrder]);

  const discountAmount = useMemo(() => {
    if (!selectedOrder) return 0;
    if (discountType === 'percentage') {
      return Math.round((orderSubtotal * discountPercent) / 100);
    } else if (discountType === 'fixed') {
      return discountFixed * 100;
    } else if (discountType === 'coupon') {
      const multiplier = couponCode === 'SAVE10' ? 0.1 : couponCode === 'SAVE20' ? 0.2 : couponCode === 'FIFTY' ? 0.5 : 0;
      return Math.round(orderSubtotal * multiplier);
    } else if (discountType === 'manager') {
      return managerDiscountApproved ? Math.round((orderSubtotal * discountPercent) / 100) : 0;
    } else if (discountType === 'staff') {
      return Math.round((orderSubtotal * 15) / 100);
    }
    return 0;
  }, [selectedOrder, discountType, discountPercent, discountFixed, couponCode, managerDiscountApproved]);

  const finalTax = useMemo(() => {
    const afterDiscount = Math.max(0, orderSubtotal - discountAmount);
    return Math.round((afterDiscount * taxRate) / 100);
  }, [orderSubtotal, discountAmount, taxRate]);

  const finalServiceCharge = useMemo(() => {
    const afterDiscount = Math.max(0, orderSubtotal - discountAmount);
    return Math.round((afterDiscount * serviceChargeRate) / 100);
  }, [orderSubtotal, discountAmount, serviceChargeRate]);

  const computedTotal = useMemo(() => {
    return Math.max(0, orderSubtotal - discountAmount) + finalTax + finalServiceCharge;
  }, [orderSubtotal, discountAmount, finalTax, finalServiceCharge]);

  const roundedTotal = useMemo(() => {
    return Math.round(computedTotal / 100) * 100;
  }, [computedTotal]);

  const roundOffAmount = useMemo(() => {
    return roundedTotal - computedTotal;
  }, [roundedTotal, computedTotal]);

  const totalPaidInMixed = useMemo(() => {
    const cash = parseFloat(cashAmount || '0') * 100;
    const upi = parseFloat(upiAmount || '0') * 100;
    const card = parseFloat(cardAmount || '0') * 100;
    const wallet = parseFloat(walletAmount || '0') * 100;
    return cash + upi + card + wallet;
  }, [cashAmount, upiAmount, cardAmount, walletAmount]);

  const handleOpenShift = async () => {
    if (!user?.tenantId || !openingCashInput.trim()) return;
    try {
      const openingCents = parseFloat(openingCashInput) * 100;
      if (isNaN(openingCents) || openingCents < 0) {
        toast.error('Please enter a valid positive opening cash amount.');
        return;
      }
      const shiftsCol = collection(db, 'restaurants', user.tenantId, 'shifts');
      
      const newShift: Omit<IShiftReport, 'id'> = {
        tenantId: user.tenantId,
        openedBy: user.uid,
        openedByName: user.displayName || user.email || 'Owner',
        openingCash: openingCents,
        openingTime: new Date().toISOString(),
        status: 'open',
        cashSales: 0,
        upiSales: 0,
        cardSales: 0,
        walletSales: 0,
        totalRefunds: 0,
        totalDiscounts: 0,
        totalComplimentaryValue: 0,
        expectedClosingCash: openingCents,
        operator: user.displayName || user.email || 'Owner'
      };

      await addDoc(shiftsCol, newShift);
      toast.success('Cash Drawer Shift opened! POS desk active.');
      setIsOpeningShiftOpen(false);
      setOpeningCashInput('');

      logEvent(user.tenantId, {
        eventType: 'Shift Opened',
        eventCategory: 'Billing',
        performedBy: user.displayName || user.email || 'Owner',
        performedByRole: user.role || 'owner',
        title: 'POS Shift Drawer Opened',
        description: `Operator ${newShift.openedByName} opened a new shift drawer with ${formatPrice(openingCents, currencySymbol)} cash.`
      });
    } catch (e) {
      console.error(e);
      toast.error('Failed to open shift.');
    }
  };

  const handleCloseShift = async () => {
    if (!user?.tenantId || !activeShift?.id || !actualClosingCashInput.trim()) return;
    try {
      const actualCents = parseFloat(actualClosingCashInput) * 100;
      if (isNaN(actualCents) || actualCents < 0) {
        toast.error('Please enter a valid positive closing cash amount.');
        return;
      }
      const diff = actualCents - shiftCalculations.expectedClosingCash;
      
      const shiftRef = doc(db, 'restaurants', user.tenantId, 'shifts', activeShift.id);
      
      const updatedShift = {
        status: 'closed' as const,
        closingTime: new Date().toISOString(),
        closedBy: user.uid,
        closedByName: user.displayName || user.email || 'Owner',
        cashSales: shiftCalculations.cashSales,
        upiSales: shiftCalculations.upiSales,
        cardSales: shiftCalculations.cardSales,
        walletSales: shiftCalculations.walletSales,
        totalRefunds: shiftCalculations.totalRefunds,
        totalDiscounts: shiftCalculations.totalDiscounts,
        totalComplimentaryValue: shiftCalculations.totalComplimentaryValue,
        expectedClosingCash: shiftCalculations.expectedClosingCash,
        actualClosingCash: actualCents,
        difference: diff,
        updatedAt: new Date().toISOString()
      };

      await updateDoc(shiftRef, updatedShift);
      toast.success('Shift drawer closed. Summary report generated.');
      setIsClosingShiftOpen(false);
      setActualClosingCashInput('');

      logEvent(user.tenantId, {
        eventType: 'Shift Closed',
        eventCategory: 'Billing',
        performedBy: user.displayName || user.email || 'Owner',
        performedByRole: user.role || 'owner',
        title: 'POS Shift Drawer Closed',
        description: `Operator completed shift. Expected Cash: ${formatVal(shiftCalculations.expectedClosingCash)}. Actual: ${formatVal(actualCents)}. Diff: ${formatVal(diff)}.`
      });
    } catch (e) {
      console.error(e);
      toast.error('Failed to close shift.');
    }
  };

  const handleHoldBill = async () => {
    if (!selectedOrder || !user?.tenantId) return;
    
    const reason = holdReason === 'Custom' ? customHoldReason : holdReason;
    if (!reason.trim()) {
      toast.error('Please enter a hold reason.');
      return;
    }

    try {
      const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', selectedOrder.orderId);
      await updateDoc(orderRef, {
        isHeld: true,
        holdReason: reason,
        heldAt: new Date().toISOString(),
        updatedAt: new Date().toISOString()
      });

      toast.success(`Bill for Table ${selectedOrder.tableNumber} is put on hold.`);
      setIsHoldBillOpen(false);
      setIsCheckoutOpen(false);
      setSelectedOrder(null);

      logEvent(user.tenantId, {
        eventType: 'Bill Held',
        eventCategory: 'Billing',
        performedBy: user.displayName || user.email || 'Owner',
        performedByRole: user.role || 'owner',
        orderId: selectedOrder.orderId,
        tableNumber: selectedOrder.tableNumber,
        title: 'Bill Put on Hold',
        description: `Order check paused. Reason: ${reason}`
      });
    } catch (e) {
      console.error(e);
      toast.error('Failed to hold bill.');
    }
  };

  const handleResumeBill = async (order: IOrder) => {
    if (!user?.tenantId) return;
    try {
      const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', order.orderId);
      await updateDoc(orderRef, {
        isHeld: false,
        resumedAt: new Date().toISOString(),
        updatedAt: new Date().toISOString()
      });

      toast.success(`Resumed bill for Table ${order.tableNumber}.`);
      setSelectedOrder({ ...order, isHeld: false });
      
      setDiscountPercent(order.discountPercent || 0);
      setDiscountFixed(0);
      setDiscountType(order.discountType || 'percentage');
      setPaymentMode('cash');
      setCashAmount('');
      setUpiAmount('');
      setCardAmount('');
      setWalletAmount('');
      setIsCheckoutOpen(true);

      logEvent(user.tenantId, {
        eventType: 'Bill Resumed',
        eventCategory: 'Billing',
        performedBy: user.displayName || user.email || 'Owner',
        performedByRole: user.role || 'owner',
        orderId: order.orderId,
        tableNumber: order.tableNumber,
        title: 'Bill Resumed',
        description: `Held bill for Table ${order.tableNumber} was resumed for payment processing.`
      });
    } catch (e) {
      console.error(e);
      toast.error('Failed to resume bill.');
    }
  };

  const handleMarkItemComplimentary = async () => {
    if (!selectedOrder || !complimentaryItemTarget || !user?.tenantId) return;
    if (!complimentaryReason.trim()) {
      toast.error('Please input an audit reason.');
      return;
    }

    try {
      const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', selectedOrder.orderId);
      const updatedItems = selectedOrder.items.map(it => {
        if (it.itemId === complimentaryItemTarget.itemId) {
          return {
            ...it,
            isComplimentary: true,
            complimentaryReason: complimentaryReason,
            complimentaryApprovedBy: user.uid,
            complimentaryApprovedByName: user.displayName || user.email || 'Owner',
            complimentaryAt: new Date().toISOString()
          };
        }
        return it;
      });

      const newSubtotal = updatedItems.reduce((sum, it) => {
        if (it.isComplimentary) return sum;
        return sum + (it.pricePerUnit * it.count);
      }, 0);
      const newTax = Math.round(newSubtotal * taxRate / 100);
      const newService = Math.round(newSubtotal * serviceChargeRate / 100);
      const newTotal = newSubtotal + newTax + newService;

      await updateDoc(orderRef, {
        items: updatedItems,
        subtotal: newSubtotal,
        tax: newTax,
        serviceCharge: newService,
        total: newTotal,
        updatedAt: new Date().toISOString()
      });

      const updatedOrder = { 
        ...(selectedOrder as IOrder), 
        items: updatedItems, 
        subtotal: newSubtotal, 
        tax: newTax, 
        serviceCharge: newService,
        total: newTotal 
      };

      setSelectedOrder(updatedOrder);
      setIsComplimentaryModalOpen(false);
      setComplimentaryReason('');
      setComplimentaryItemTarget(null);
      toast.success(`${complimentaryItemTarget.name} marked complimentary!`);

      logEvent(user.tenantId, {
        eventType: 'Complimentary Item Added',
        eventCategory: 'Billing',
        performedBy: user.displayName || user.email || 'Owner',
        performedByRole: user.role || 'owner',
        orderId: selectedOrder.orderId,
        tableNumber: selectedOrder.tableNumber,
        title: 'Complimentary Item Approved',
        description: `${complimentaryItemTarget.name} marked as free. Reason: ${complimentaryReason}`
      });
    } catch (e) {
      console.error(e);
      toast.error('Failed to mark item complimentary.');
    }
  };

  const handleReprintInvoice = async () => {
    if (!selectedOrder || !user?.tenantId) return;
    
    try {
      const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', selectedOrder.orderId);
      const currentReprints = selectedOrder.reprintCount || 0;
      const nextCount = currentReprints + 1;
      
      const newLog = {
        reprintedBy: user.uid,
        reprintedByName: user.displayName || user.email || 'Owner',
        timestamp: new Date().toISOString(),
        reason: reprintReason || 'Standard Reprint'
      };

      const updatedLogs = [...(selectedOrder.reprintsLog || []), newLog];

      await updateDoc(orderRef, {
        reprintCount: nextCount,
        reprintsLog: updatedLogs,
        updatedAt: new Date().toISOString()
      });

      const updatedOrder = {
        ...(selectedOrder as IOrder),
        reprintCount: nextCount,
        reprintsLog: updatedLogs
      };

      setSelectedOrder(updatedOrder);
      setIsReprintModalOpen(false);
      setReprintReason('');
      
      toast.success(`Reprint Copy #${nextCount} logged — opening print dialog.`);
      openPrintableInvoice(updatedOrder, { isPdf: false });
      
      logEvent(user.tenantId, {
        eventType: 'Invoice Reprinted',
        eventCategory: 'Billing',
        performedBy: user.displayName || user.email || 'Owner',
        performedByRole: user.role || 'owner',
        orderId: selectedOrder.orderId,
        tableNumber: selectedOrder.tableNumber,
        title: 'Invoice Reprinted',
        description: `Invoice ${selectedOrder.invoiceNumber} reprinted (Total copies: ${nextCount}). Reason: ${newLog.reason}`
      });
    } catch (e) {
      console.error(e);
      toast.error('Failed to log reprint.');
    }
  };

  const requestDiscountApproval = (percent: number, type: any) => {
    setPendingDiscountValue(percent);
    setPendingDiscountType(type);
    setIsPinModalOpen(true);
  };

  const handleVerifyManagerPin = () => {
    if (managerPin === '1234' || managerPin === '0000') {
      toast.success('Manager discount approved!');
      setManagerDiscountApproved(true);
      setDiscountPercent(pendingDiscountValue);
      setDiscountType(pendingDiscountType);
      setIsPinModalOpen(false);
      setManagerPin('');

      if (user?.tenantId && selectedOrder) {
        logEvent(user.tenantId, {
          eventType: 'Discount Approved',
          eventCategory: 'Billing',
          performedBy: user.displayName || user.email || 'Owner',
          performedByRole: user.role || 'owner',
          orderId: selectedOrder.orderId,
          tableNumber: selectedOrder.tableNumber,
          title: 'Large Discount Authorized',
          description: `Supervisor approved a ${pendingDiscountValue}% discount on Order #${selectedOrder.orderId.substring(0, 8)}.`
        });
      }
    } else {
      toast.error('Invalid PIN code! Approval rejected.');
    }
  };

  const handleDiscountChange = (type: any, val: number) => {
    const isLarge = type === 'percentage' && val > 20;
    const isManagerDiscount = type === 'manager';
    
    if (isLarge || isManagerDiscount) {
      requestDiscountApproval(val, type);
    } else {
      setDiscountType(type);
      if (type === 'percentage') setDiscountPercent(val);
      else if (type === 'fixed') setDiscountFixed(val);
      else if (type === 'coupon') setDiscountPercent(0);
      else if (type === 'staff') setDiscountPercent(15);
    }
  };

  const handleModifyQuantity = async (item: IOrderItem, change: number) => {
    if (!selectedOrder || !user?.tenantId) return;
    
    const newCount = item.count + change;
    if (newCount < 1) {
      toast.error('Quantity cannot be less than 1. Remove the item instead.');
      return;
    }

    const confirmChange = window.confirm(`Confirm editing quantity of ${item.name} from ${item.count} to ${newCount}?`);
    if (!confirmChange) return;

    try {
      const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', selectedOrder.orderId);
      const updatedItems = selectedOrder.items.map(it => {
        if (it.itemId === item.itemId) {
          return { ...it, count: newCount };
        }
        return it;
      });

      const subtotal = updatedItems.reduce((sum, it) => {
        if (it.isComplimentary) return sum;
        return sum + (it.pricePerUnit * it.count);
      }, 0);
      const tax = Math.round(subtotal * taxRate / 100);
      const total = subtotal + tax;

      await updateDoc(orderRef, {
        items: updatedItems,
        subtotal,
        tax,
        total,
        updatedAt: new Date().toISOString()
      });

      setSelectedOrder(prev => prev ? { ...prev, items: updatedItems, subtotal, tax, total } : null);
      toast.success('Quantity updated successfully!');
    } catch (e) {
      console.error(e);
      toast.error('Failed to update item quantity.');
    }
  };

  const handleRemoveItem = async (item: IOrderItem) => {
    if (!selectedOrder || !user?.tenantId) return;

    const confirmRemove = window.confirm(`Are you sure you want to remove ${item.name} from this bill?`);
    if (!confirmRemove) return;

    try {
      const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', selectedOrder.orderId);
      const updatedItems = selectedOrder.items.filter(it => it.itemId !== item.itemId);

      if (updatedItems.length === 0) {
        toast.error('An order must contain at least one item. You can cancel the order instead.');
        return;
      }

      const subtotal = updatedItems.reduce((sum, it) => {
        if (it.isComplimentary) return sum;
        return sum + (it.pricePerUnit * it.count);
      }, 0);
      const tax = Math.round(subtotal * taxRate / 100);
      const total = subtotal + tax;

      await updateDoc(orderRef, {
        items: updatedItems,
        subtotal,
        tax,
        total,
        updatedAt: new Date().toISOString()
      });

      setSelectedOrder(prev => prev ? { ...prev, items: updatedItems, subtotal, tax, total } : null);
      toast.success('Item removed from order.');
    } catch (e) {
      console.error(e);
      toast.error('Failed to remove item.');
    }
  };

  const handleCompletePayment = async () => {
    if (!selectedOrder || !user?.tenantId) return;
    if (!activeShift) {
      toast.error('Cash Drawer shift must be open to settle transactions!');
      return;
    }

    let paymentBreakdown: IPaymentBreakdown = { cash: 0, upi: 0, card: 0, wallet: 0 };

    if (paymentMode === 'mixed') {
      const cashVal = parseFloat(cashAmount || '0') * 100;
      const upiVal = parseFloat(upiAmount || '0') * 100;
      const cardVal = parseFloat(cardAmount || '0') * 100;
      const walletVal = parseFloat(walletAmount || '0') * 100;
      if (isNaN(cashVal) || isNaN(upiVal) || isNaN(cardVal) || isNaN(walletVal) || cashVal < 0 || upiVal < 0 || cardVal < 0 || walletVal < 0) {
        toast.error('Please enter valid positive numeric breakdown amounts.');
        return;
      }
      const totalPaid = cashVal + upiVal + cardVal + walletVal;
      if (Math.abs(totalPaid - roundedTotal) > 2) {
        toast.error(`Total breakdown sum (${formatVal(totalPaid)}) must match grand total (${formatVal(roundedTotal)})`);
        return;
      }
      paymentBreakdown = {
        cash: cashVal,
        upi: upiVal,
        card: cardVal,
        wallet: walletVal
      };
    } else {
      paymentBreakdown[paymentMode as 'cash' | 'upi' | 'card' | 'wallet'] = roundedTotal;
    }

    try {
      const timestampPart = new Date().toISOString().slice(0, 10).replace(/-/g, '');
      const randomSeq = Math.floor(1000 + Math.random() * 9000);
      const invoiceNo = `INV-${timestampPart}-${randomSeq}`;

      const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', selectedOrder.orderId);

      const updatedOrderData = {
        status: 'COMPLETED',
        paymentStatus: 'paid' as TPaymentStatus,
        paymentMethods: paymentBreakdown,
        invoiceNumber: invoiceNo,
        subtotal: orderSubtotal,
        discount: discountAmount,
        discountType: discountType,
        discountPercent: discountPercent,
        discountLabel: discountType === 'percentage' ? `${discountPercent}%` : discountType === 'fixed' ? `${formatVal(discountAmount)}` : discountType,
        tax: finalTax,
        serviceCharge: finalServiceCharge,
        roundOff: roundOffAmount,
        total: roundedTotal,
        paidAt: new Date().toISOString(),
        processedBy: user.uid,
        processedByName: user.displayName || user.email || 'Owner',
        updatedAt: new Date().toISOString()
      };

      await updateDoc(orderRef, updatedOrderData);

      const tableObj = tables.find(t => String(t.number) === String(selectedOrder.tableNumber));
      if (tableObj) {
        const tableRef = doc(db, 'restaurants', user.tenantId, 'tables', tableObj.id);
        await updateDoc(tableRef, {
          status: 'cleaning',
          cleaningStartedAt: new Date().toISOString()
        });
      }

      const transCol = collection(db, 'restaurants', user.tenantId, 'transactions');
      await addDoc(transCol, {
        orderId: selectedOrder.orderId,
        tenantId: user.tenantId,
        tableNumber: selectedOrder.tableNumber,
        waiterName: selectedOrder.waiterName || 'Server',
        waiterId: selectedOrder.waiterId || '',
        invoiceNumber: invoiceNo,
        items: selectedOrder.items,
        subtotal: orderSubtotal,
        discount: discountAmount,
        tax: finalTax,
        serviceCharge: finalServiceCharge,
        roundOff: roundOffAmount,
        total: roundedTotal,
        paymentStatus: 'paid',
        paymentMethods: paymentBreakdown,
        processedBy: user.uid,
        processedByName: user.displayName || user.email || 'Owner',
        createdAt: new Date().toISOString()
      });

      logEvent(user.tenantId, {
        eventType: 'Payment Completed',
        eventCategory: 'Payment',
        performedBy: user.displayName || user.email || 'Owner',
        performedByRole: user.role || 'owner',
        orderId: selectedOrder.orderId,
        tableNumber: selectedOrder.tableNumber,
        title: 'Payment Completed',
        description: `Grand total of ${formatVal(roundedTotal)} settled for Table ${selectedOrder.tableNumber}. Invoice ${invoiceNo} generated.`
      });

      // Synchronize with canonical bill for real-time customer and waiter updates
      try {
        await billingService.settleBillPayment(user.tenantId, selectedOrder.orderId, {
          method: (paymentMode as any) || 'cash',
          breakdown: paymentBreakdown,
          processedBy: user.uid,
          processedByName: user.displayName || user.email || 'Reception / Owner',
          processedByRole: 'owner',
          invoiceNumber: invoiceNo,
          roundOff: roundOffAmount
        });
      } catch (billErr) {
        console.warn('[OwnerBilling] Canonical bill settlement sync warning:', billErr);
      }

      toast.success('Invoice settled and table closed!', { icon: '💰' });
      setIsCheckoutOpen(false);
      
      const refreshedOrder = { ...(selectedOrder as IOrder), ...updatedOrderData } as IOrder;
      setSelectedOrder(refreshedOrder);
      setIsInvoicePreviewOpen(true);
    } catch (e) {
      console.error(e);
      toast.error('Failed to complete transaction.');
    }
  };

  const handleProcessRefund = async () => {
    if (!refundTargetOrder || !user?.tenantId || !refundReason.trim()) {
      toast.error('Please enter a valid reason for the refund action.');
      return;
    }

    setIsRefunding(true);
    try {
      const orderRef = doc(db, 'restaurants', user.tenantId, 'orders', refundTargetOrder.orderId);
      const isFull = refundType === 'full' || refundType === 'void';
      const refAmt = isFull ? (refundTargetOrder.total || 0) : parseFloat(refundAmountInput || '0') * 100;

      if (isNaN(refAmt) || (!isFull && (refAmt <= 0 || refAmt > (refundTargetOrder.total || 0)))) {
        toast.error('Partial refund amount must be greater than zero and less than the bill total.');
        setIsRefunding(false);
        return;
      }

      const nextStatus = refundType === 'void' ? 'cancelled' : 'refunded';

      await updateDoc(orderRef, {
        paymentStatus: nextStatus as TPaymentStatus,
        updatedAt: new Date().toISOString()
      });

      const refundCol = collection(db, 'restaurants', user.tenantId, 'refunds');
      await addDoc(refundCol, {
        orderId: refundTargetOrder.orderId,
        tenantId: user.tenantId,
        invoiceNumber: refundTargetOrder.invoiceNumber || 'INV-UNKNOWN',
        tableNumber: refundTargetOrder.tableNumber,
        refundType,
        refundAmount: refAmt,
        reason: refundReason,
        approvedBy: user.uid,
        approvedByName: user.displayName || user.email || 'Owner',
        refundedAt: new Date().toISOString(),
        paymentMethod: 'original'
      });

      logEvent(user.tenantId, {
        eventType: refundType === 'void' ? 'Void' : 'Refund',
        eventCategory: 'Billing',
        performedBy: user.displayName || user.email || 'Owner',
        performedByRole: user.role || 'owner',
        orderId: refundTargetOrder.orderId,
        tableNumber: refundTargetOrder.tableNumber,
        title: refundType === 'void' ? 'Invoice Voided' : 'Refund Processed',
        description: `Invoice ${refundTargetOrder.invoiceNumber} processed as ${refundType}. Amount: ${formatVal(refAmt)}. Reason: ${refundReason}`
      });

      toast.success(refundType === 'void' ? 'Invoice Voided successfully.' : 'Refund issued successfully!');
      setIsRefundModalOpen(false);
      setRefundReason('');
      setRefundAmountInput('');
      setRefundTargetOrder(null);
    } catch (e) {
      console.error(e);
      toast.error('Failed to issue refund.');
    } finally {
      setIsRefunding(false);
    }
  };

  const escapeHtmlStr = (val: string) =>
    String(val)
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;');

  const resolveOrderInvoiceSnapshot = (order: IOrder) => {
    const restaurantDisplayName =
      tenantSettings?.restaurantName ||
      tenantSettings?.name ||
      (order as any)?.restaurantName ||
      'SpiralDine Restaurant';
    const restaurantAddrText =
      formatAddress(tenantSettings?.address) ||
      [tenantSettings?.address?.street, tenantSettings?.address?.city].filter(Boolean).join(', ') ||
      tenantSettings?.location ||
      'Main Dining Outlet';
    const gstText = tenantSettings?.gstNumber || tenantSettings?.gstin || '07AAAAA1111A1Z1';
    const fssaiText = tenantSettings?.fssaiNumber || tenantSettings?.fssai || '12345678901234';
    const invoiceNo =
      order.invoiceNumber || `INV-${String(order.orderId || '').slice(-6).toUpperCase() || 'TEMP'}`;
    const tableLabel = `T-${order.tableNumber || 'Walk-In'}`;
    const waiterLabel = order.waiterName || 'Server';
    const ts = new Date(order.paidAt || order.createdAt || Date.now());
    const dateStr = ts.toLocaleDateString();
    const timeStr = ts.toLocaleTimeString();
    const customerName = order.customerName || 'Guest';
    const customerEmail = ((order as any).customerEmail || '') as string;
    const customerPhone = ((order as any).customerPhone || '') as string;

    const rawTotalField = Number(order.total || 0);
    const resolvedItems = (order.items || []).map((item: any) => {
      const qty = Number(item.count ?? item.quantity ?? 1) || 1;
      const hasCentsField = item.pricePerUnit !== undefined && item.pricePerUnit !== null;
      const rawUnit = Number(hasCentsField ? item.pricePerUnit : (item.price ?? 0)) || 0;
      const looksLikeRupees =
        !hasCentsField && rawUnit > 0 && rawUnit < 1000 && (rawTotalField === 0 || rawTotalField < 15000);
      const unitCents = looksLikeRupees ? Math.round(rawUnit * 100) : rawUnit;
      const lineCents = item.isComplimentary ? 0 : unitCents * qty;
      return {
        ...item,
        _qty: qty,
        _unitCents: unitCents,
        _lineCents: lineCents,
      };
    });

    const fallbackItemsSubtotal = resolvedItems.reduce((acc, it) => acc + it._lineCents, 0);
    const displaySubtotal = Number(order.subtotal || 0) > 0 ? Number(order.subtotal) : fallbackItemsSubtotal;
    const displayTax = Number(order.tax || 0);
    const displayService = Number(order.serviceCharge || 0);
    const displayDiscount = Number(order.discount || 0);
    const displayRoundOff = Number(order.roundOff || 0);
    const displayTotal =
      rawTotalField > 0
        ? rawTotalField
        : Math.max(0, displaySubtotal - displayDiscount + displayTax + displayService + displayRoundOff);

    const m: Partial<IPaymentBreakdown> = order.paymentMethods || {};
    const parts: string[] = [];
    if (m.cash) parts.push(`Cash: ${formatVal(m.cash)}`);
    if (m.upi) parts.push(`UPI: ${formatVal(m.upi)}`);
    if (m.card) parts.push(`Card: ${formatVal(m.card)}`);
    if (m.wallet) parts.push(`Wallet: ${formatVal(m.wallet)}`);
    const settlementText =
      parts.join(' + ') ||
      (order.paymentMethod ? String(order.paymentMethod) : '') ||
      (order.paymentStatus === 'paid' ? 'Paid' : 'Pending Settlement');

    const tenantIdVal = user?.tenantId || (order as any)?.tenantId || '';
    const orderIdVal = order.orderId || (order as any)?.id || '';
    const origin =
      typeof window !== 'undefined' && window.location?.origin
        ? window.location.origin
        : 'https://dine.spiralworld.in';
    const verificationUrl =
      tenantIdVal && orderIdVal
        ? `${origin}/verify-invoice?tenant=${encodeURIComponent(tenantIdVal)}&order=${encodeURIComponent(
            orderIdVal
          )}&inv=${encodeURIComponent(invoiceNo)}`
        : `${origin}/verify-invoice?inv=${encodeURIComponent(invoiceNo)}`;

    return {
      restaurantDisplayName,
      restaurantAddrText,
      gstText,
      fssaiText,
      invoiceNo,
      verificationUrl,
      tableLabel,
      waiterLabel,
      dateStr,
      timeStr,
      customerName,
      customerEmail,
      customerPhone,
      resolvedItems,
      displaySubtotal,
      displayTax,
      displayService,
      displayDiscount,
      displayRoundOff,
      displayTotal,
      settlementText,
    };
  };

  useEffect(() => {
    if (!isInvoicePreviewOpen || !selectedOrder) {
      setInvoiceQrDataUrl('');
      return;
    }
    let cancelled = false;
    const snap = resolveOrderInvoiceSnapshot(selectedOrder);
    QRCode.toDataURL(snap.verificationUrl, {
      width: 240,
      margin: 1,
      errorCorrectionLevel: 'M',
      color: { dark: '#18201D', light: '#FFFFFF' },
    })
      .then((url) => {
        if (!cancelled) setInvoiceQrDataUrl(url);
      })
      .catch(() => {
        if (!cancelled) setInvoiceQrDataUrl('');
      });
    return () => {
      cancelled = true;
    };
  }, [isInvoicePreviewOpen, selectedOrder, user?.tenantId, tenantSettings]);

  const openPrintableInvoice = async (order: IOrder, options: { isPdf?: boolean } = {}) => {
    const snap = resolveOrderInvoiceSnapshot(order);
    let qrSrc = invoiceQrDataUrl;
    if (!qrSrc) {
      try {
        qrSrc = await QRCode.toDataURL(snap.verificationUrl, {
          width: 220,
          margin: 1,
          errorCorrectionLevel: 'M',
          color: { dark: '#18201D', light: '#FFFFFF' },
        });
      } catch {
        qrSrc = '';
      }
    }
    const qrPrintBlock = qrSrc
      ? `<div style="margin-top:12px;padding:12px;background:#fff;border:1px solid #E5E0D9;border-radius:10px;text-align:center;">
           <img src="${qrSrc}" alt="Verification QR" style="width:110px;height:110px;display:block;margin:0 auto;" />
           <div style="font-size:9px;font-weight:700;margin-top:6px;letter-spacing:0.6px;">SCAN TO VERIFY SETTLED CHECK</div>
         </div>`
      : '';
    const reprintBanner = order.reprintCount
      ? `<div style="background:#fef3c7;color:#92400e;border:1px solid #fcd34d;border-radius:8px;padding:6px 10px;text-align:center;font-weight:700;font-size:11px;letter-spacing:1.2px;margin-bottom:14px;text-transform:uppercase;">Reprint Copy #${order.reprintCount}</div>`
      : '';
    const rowsHtml = snap.resolvedItems
      .map(
        (it) => `
        <tr>
          <td style="padding:6px 6px 6px 0;font-weight:600;">${escapeHtmlStr(it.name)}${
          it.isComplimentary
            ? ' <span style="font-size:9px;background:#fef3c7;color:#92400e;padding:1px 4px;border-radius:4px;">COMP</span>'
            : ''
        }</td>
          <td style="padding:6px 4px;text-align:center;color:#52606D;">x${it._qty}</td>
          <td style="padding:6px 0 6px 6px;text-align:right;font-weight:700;">${escapeHtmlStr(formatVal(it._lineCents))}</td>
        </tr>`
      )
      .join('');
    const discountHtml =
      snap.displayDiscount > 0
        ? `<tr><td style="padding:3px 0;color:#059669;">Discount (${escapeHtmlStr(order.discountLabel || 'Offer')})</td><td style="text-align:right;color:#059669;">-${escapeHtmlStr(formatVal(snap.displayDiscount))}</td></tr>`
        : '';
    const roundOffHtml =
      snap.displayRoundOff !== 0
        ? `<tr><td style="padding:3px 0;color:#64748B;">Round Off</td><td style="text-align:right;color:#64748B;">${snap.displayRoundOff > 0 ? '+' : ''}${escapeHtmlStr(formatVal(snap.displayRoundOff))}</td></tr>`
        : '';

    const htmlDoc = `<!DOCTYPE html>
<html>
<head>
  <meta charset="utf-8" />
  <title>${escapeHtmlStr(snap.invoiceNo)}</title>
  <style>
    @page { margin: 12mm; }
    body { font-family: ui-monospace, SFMono-Regular, Menlo, Monaco, Consolas, monospace; color: #18201D; margin: 0; padding: 16px; background: #fff; }
    .receipt { max-width: 440px; margin: 0 auto; border: 1px solid #E5E0D9; border-radius: 14px; padding: 20px; background: #FAF8F4; }
    .divider { border-top: 1px dashed #D8DDD6; margin: 12px 0; }
    table { width: 100%; border-collapse: collapse; font-size: 12px; }
  </style>
</head>
<body>
  <div class="receipt">
    ${reprintBanner}
    <div style="text-align:center;">
      <div style="font-size:16px;font-weight:800;letter-spacing:1px;text-transform:uppercase;">${escapeHtmlStr(snap.restaurantDisplayName)}</div>
      <div style="font-size:11px;color:#52606D;margin-top:4px;">${escapeHtmlStr(snap.restaurantAddrText)}</div>
      <div style="font-size:10px;color:#52606D;font-weight:700;margin-top:4px;">GSTIN: ${escapeHtmlStr(snap.gstText)} · FSSAI: ${escapeHtmlStr(snap.fssaiText)}</div>
    </div>
    <div class="divider"></div>
    <table style="font-size:11px;color:#52606D;">
      <tr>
        <td><b>INVOICE NO:</b> ${escapeHtmlStr(snap.invoiceNo)}</td>
        <td style="text-align:right;"><b>DATE:</b> ${escapeHtmlStr(snap.dateStr)}</td>
      </tr>
      <tr>
        <td><b>TABLE NO:</b> ${escapeHtmlStr(snap.tableLabel)}</td>
        <td style="text-align:right;"><b>TIME:</b> ${escapeHtmlStr(snap.timeStr)}</td>
      </tr>
      <tr>
        <td><b>WAITER:</b> ${escapeHtmlStr(snap.waiterLabel)}</td>
        <td style="text-align:right;"><b>CLIENT:</b> ${escapeHtmlStr(snap.customerName)}</td>
      </tr>
    </table>
    <div class="divider"></div>
    <table>
      <thead>
        <tr style="font-size:10px;color:#64748B;text-transform:uppercase;border-bottom:1px solid #E5E0D9;">
          <th style="text-align:left;padding-bottom:6px;">Item Description</th>
          <th style="text-align:center;padding-bottom:6px;">Qty</th>
          <th style="text-align:right;padding-bottom:6px;">Price</th>
        </tr>
      </thead>
      <tbody>${rowsHtml}</tbody>
    </table>
    <div class="divider"></div>
    <table style="font-size:12px;">
      <tr><td style="padding:3px 0;color:#52606D;">Subtotal</td><td style="text-align:right;font-weight:600;">${escapeHtmlStr(formatVal(snap.displaySubtotal))}</td></tr>
      ${discountHtml}
      <tr><td style="padding:3px 0;color:#52606D;">Taxes (CGST+SGST)</td><td style="text-align:right;font-weight:600;">${escapeHtmlStr(formatVal(snap.displayTax))}</td></tr>
      <tr><td style="padding:3px 0;color:#52606D;">Service Charge</td><td style="text-align:right;font-weight:600;">${escapeHtmlStr(formatVal(snap.displayService))}</td></tr>
      ${roundOffHtml}
      <tr style="border-top:1px solid #E5E0D9;font-size:14px;font-weight:800;">
        <td style="padding-top:8px;">Grand Final Total</td>
        <td style="padding-top:8px;text-align:right;color:#059669;">${escapeHtmlStr(formatVal(snap.displayTotal))}</td>
      </tr>
    </table>
    <div style="margin-top:12px;padding:10px;background:#fff;border:1px solid #E5E0D9;border-radius:10px;font-size:11px;">
      <div style="font-weight:700;color:#52606D;text-transform:uppercase;font-size:9px;">Settlement Info</div>
      <div style="font-weight:700;margin-top:2px;">${escapeHtmlStr(snap.settlementText)}</div>
    </div>
    ${qrPrintBlock}
    <div style="text-align:center;font-size:10px;color:#64748B;margin-top:14px;">
      Thank you! Visit again. · Powered by Spiral Dine
    </div>
  </div>
</body>
</html>`;

    const prevTitle = document.title;
    const iframe = document.createElement('iframe');
    iframe.style.position = 'fixed';
    iframe.style.right = '0';
    iframe.style.bottom = '0';
    iframe.style.width = '0';
    iframe.style.height = '0';
    iframe.style.border = '0';
    iframe.srcdoc = htmlDoc;

    const cleanup = () => {
      document.title = prevTitle;
      setTimeout(() => {
        if (iframe.parentNode) iframe.parentNode.removeChild(iframe);
      }, 500);
    };

    iframe.onload = () => {
      try {
        document.title = snap.invoiceNo;
        const win = iframe.contentWindow;
        if (!win) {
          cleanup();
          toast.error('Unable to open print preview.');
          return;
        }
        win.onafterprint = cleanup;
        win.focus();
        win.print();
        if (options.isPdf) {
          toast.success(`Select "Save as PDF" in the print dialog to save ${snap.invoiceNo}.pdf`);
        }
        setTimeout(cleanup, 60000);
      } catch (err) {
        cleanup();
        console.error(err);
        toast.error('Print preview failed to open.');
      }
    };

    document.body.appendChild(iframe);
  };

  const buildWhatsAppShareText = (order: IOrder) => {
    const s = resolveOrderInvoiceSnapshot(order);
    const lines = [
      `*${s.restaurantDisplayName}* — Settlement Invoice`,
      `Invoice: *${s.invoiceNo}* | Table: ${s.tableLabel}`,
      `Guest: ${s.customerName} | Waiter: ${s.waiterLabel}`,
      `Date: ${s.dateStr} ${s.timeStr}`,
      `--------------------------------`,
      ...s.resolvedItems.map((it) => `${it._qty}x ${it.name} — ${formatVal(it._lineCents)}`),
      `--------------------------------`,
      `Subtotal: ${formatVal(s.displaySubtotal)}`,
      ...(s.displayDiscount > 0 ? [`Discount: -${formatVal(s.displayDiscount)}`] : []),
      `Taxes (CGST+SGST): ${formatVal(s.displayTax)}`,
      ...(s.displayService > 0 ? [`Service Charge: ${formatVal(s.displayService)}`] : []),
      `*Grand Final Total: ${formatVal(s.displayTotal)}*`,
      `Settlement: ${s.settlementText}`,
      `Verify Receipt: ${s.verificationUrl}`,
      `Thank you for dining with us!`,
    ];
    return lines.join('\n');
  };

  const handleSendInvoiceEmailSubmit = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!selectedOrder) return;
    const recipient = invoiceEmailTarget.trim();
    if (!recipient || !/\S+@\S+\.\S+/.test(recipient)) {
      toast.error('Please enter a valid customer email address.');
      return;
    }

    const snap = resolveOrderInvoiceSnapshot(selectedOrder);
    setIsSendingInvoiceEmail(true);
    try {
      const resp = await emailService.sendInvoiceEmail({
        email: recipient,
        customerName: snap.customerName,
        invoiceId: snap.invoiceNo,
        restaurantName: snap.restaurantDisplayName,
        tenantId: user?.tenantId,
        verificationUrl: snap.verificationUrl,
        items: snap.resolvedItems.map((it) => ({
          name: it.name,
          quantity: it._qty,
          price: formatVal(it._lineCents),
        })),
        subtotal: formatVal(snap.displaySubtotal),
        tax: formatVal(snap.displayTax),
        total: formatVal(snap.displayTotal),
      });

      if (!resp?.success || resp?.emailSent === false) {
        toast.error(resp?.error || resp?.warning || 'Unable to dispatch email via support@spiralworld.in.');
        return;
      }

      toast.success(`Invoice #${snap.invoiceNo} sent to ${recipient} via ${resp?.sender || 'support@spiralworld.in'}!`);

      if (user?.tenantId) {
        logEvent(user.tenantId, {
          eventType: 'Invoice Emailed',
          eventCategory: 'Billing',
          performedBy: user.displayName || user.email || 'Owner',
          performedByRole: user.role || 'owner',
          orderId: selectedOrder.orderId,
          tableNumber: selectedOrder.tableNumber,
          title: 'Invoice Emailed',
          description: `Invoice ${snap.invoiceNo} dispatched to ${recipient} via ${resp?.sender || 'support@spiralworld.in'}.`,
        });
      }
      setIsEmailInvoiceOpen(false);
    } catch (err: any) {
      console.error('Send invoice email error:', err);
      toast.error(err?.message || 'Unable to send email via support@spiralworld.in.');
    } finally {
      setIsSendingInvoiceEmail(false);
    }
  };

  const handleInvoiceAction = async (actionName: 'Print' | 'PDF' | 'Email' | 'WhatsApp') => {
    if (!selectedOrder) return;
    if (actionName === 'Print') {
      openPrintableInvoice(selectedOrder, { isPdf: false });
      return;
    }
    if (actionName === 'PDF') {
      openPrintableInvoice(selectedOrder, { isPdf: true });
      return;
    }
    if (actionName === 'Email') {
      setInvoiceEmailTarget(((selectedOrder as any).customerEmail || '').trim());
      setIsEmailInvoiceOpen(true);
      return;
    }
    if (actionName === 'WhatsApp') {
      const snap = resolveOrderInvoiceSnapshot(selectedOrder);
      const rawPhone = String(snap.customerPhone || '').replace(/\D/g, '');
      const caption = `*${snap.restaurantDisplayName}* — Verified Receipt *${snap.invoiceNo}* (${formatVal(snap.displayTotal)})\nVerify Check: ${snap.verificationUrl}`;

      let qrSrc = invoiceQrDataUrl;
      if (!qrSrc) {
        try {
          qrSrc = await QRCode.toDataURL(snap.verificationUrl, {
            width: 220,
            margin: 1,
            color: { dark: '#18201D', light: '#FFFFFF' },
          });
        } catch {
          qrSrc = '';
        }
      }

      try {
        const pngBlob = await renderReceiptPngBlob({
          restaurantName: snap.restaurantDisplayName,
          restaurantAddress: snap.restaurantAddrText,
          gstNumber: snap.gstText,
          fssaiNumber: snap.fssaiText,
          invoiceNo: snap.invoiceNo,
          dateStr: snap.dateStr,
          tableLabel: snap.tableLabel,
          customerName: snap.customerName,
          items: snap.resolvedItems.map((it) => ({
            name: it.name,
            quantity: it._qty,
            amountFormatted: formatVal(it._lineCents),
          })),
          subtotalFormatted: formatVal(snap.displaySubtotal),
          discountFormatted: snap.displayDiscount > 0 ? `-${formatVal(snap.displayDiscount)}` : undefined,
          taxFormatted: formatVal(snap.displayTax),
          serviceChargeFormatted: snap.displayService > 0 ? formatVal(snap.displayService) : undefined,
          totalFormatted: formatVal(snap.displayTotal),
          settlementText: snap.settlementText,
          isSettled: selectedOrder.paymentStatus === 'paid' || selectedOrder.status === 'COMPLETED',
          qrDataUrl: qrSrc,
        });

        const safeFile = `Receipt-${snap.invoiceNo.replace(/[^A-Za-z0-9_-]/g, '_')}.png`;
        const receiptFile = new File([pngBlob], safeFile, { type: 'image/png' });

        if (typeof navigator !== 'undefined' && (navigator as any).canShare?.({ files: [receiptFile] })) {
          await navigator.share({
            files: [receiptFile],
            title: `Receipt ${snap.invoiceNo} — ${snap.restaurantDisplayName}`,
            text: caption,
          });
          toast.success('Shared receipt card image!');
          return;
        }

        let copiedImage = false;
        if (typeof navigator !== 'undefined' && navigator.clipboard && typeof ClipboardItem !== 'undefined') {
          try {
            await navigator.clipboard.write([new ClipboardItem({ 'image/png': pngBlob })]);
            copiedImage = true;
          } catch {
            copiedImage = false;
          }
        }

        if (!copiedImage) {
          const objUrl = URL.createObjectURL(pngBlob);
          const a = document.createElement('a');
          a.href = objUrl;
          a.download = safeFile;
          document.body.appendChild(a);
          a.click();
          document.body.removeChild(a);
          setTimeout(() => URL.revokeObjectURL(objUrl), 5000);
        }

        const waUrl = rawPhone.length >= 10
          ? `https://wa.me/${rawPhone}?text=${encodeURIComponent(caption)}`
          : `https://wa.me/?text=${encodeURIComponent(caption)}`;
        const opened = window.open(waUrl, '_blank', 'noopener,noreferrer');

        if (copiedImage) {
          toast.success(
            opened
              ? 'Receipt image copied! Press Ctrl+V in WhatsApp to attach it.'
              : 'Receipt image copied to clipboard! Paste (Ctrl+V) in WhatsApp.'
          );
        } else {
          toast.success('Receipt image downloaded — attach it in WhatsApp!');
        }
        return;
      } catch (err) {
        console.warn('Receipt image share failed, falling back to text share:', err);
        const text = buildWhatsAppShareText(selectedOrder);
        const waUrl = rawPhone.length >= 10
          ? `https://wa.me/${rawPhone}?text=${encodeURIComponent(text)}`
          : `https://wa.me/?text=${encodeURIComponent(text)}`;
        window.open(waUrl, '_blank', 'noopener,noreferrer');
      }
    }
  };

  const filteredPaidBills = useMemo(() => {
    if (!searchQuery.trim()) return paidBillsOrders;
    const q = searchQuery.toLowerCase();
    return paidBillsOrders.filter(o => 
      o.invoiceNumber?.toLowerCase().includes(q) || 
      o.tableNumber.includes(q) ||
      (o.customerName || '').toLowerCase().includes(q)
    );
  }, [paidBillsOrders, searchQuery]);

  return (
    <div className="space-y-6 text-left select-none relative">
      {/* Cash Drawer Control Strip */}
      <div className="relative z-10 bg-white border border-[#E5E0D9] shadow-xs rounded-2xl p-4 flex flex-col md:flex-row justify-between items-center gap-4">
        <div className="flex items-center space-x-3">
          <div className={`w-3.5 h-3.5 rounded-full ${activeShift ? 'bg-[#16845B] animate-pulse' : 'bg-[#D64545]'}`} />
          <div>
            <span className="text-xs font-bold text-[#17202A]">
              Drawer Status: {activeShift ? `Shift Open (Operator: ${activeShift.operator})` : 'Closed'}
            </span>
            {activeShift && (
              <p className="text-[10px] text-[#52606D]">
                Opened at: {formatTimestamp(activeShift.openingTime)} | Expected Cash: {formatVal(shiftCalculations.expectedClosingCash)}
              </p>
            )}
          </div>
        </div>

        <div>
          {isAuthorizedOwner ? (
            activeShift ? (
              <Button 
                variant="outline" 
                size="sm" 
                onClick={() => setIsClosingShiftOpen(true)}
                className="border-[#F5CBC4] hover:border-[#D64545] bg-[#FBEAE5] text-[#B92E2E] font-bold"
              >
                <Pause className="w-3.5 h-3.5 mr-1" />
                Close Drawer Shift
              </Button>
            ) : (
              <Button 
                variant="primary" 
                size="sm" 
                onClick={() => setIsOpeningShiftOpen(true)}
                className="font-bold bg-[#16845B] hover:bg-[#126b4a] text-white"
              >
                <Play className="w-3.5 h-3.5 mr-1" />
                Open Drawer Shift
              </Button>
            )
          ) : (
            <Badge variant="muted">Drawer Gated to Owner</Badge>
          )}
        </div>
      </div>

      {/* Title */}
      <div className="flex flex-col xl:flex-row justify-between xl:items-center gap-6 relative z-10">
        <div>
          <h1 className="text-2xl font-display font-extrabold text-[#17202A] flex items-center gap-2">
            <Receipt className="w-6 h-6 text-[#C9533B]" />
            POS & Billing Desk
          </h1>
          <p className="text-xs text-[#52606D] font-semibold">Central financial desk: generate invoices, manage discount rates, process cash drawers and refunds.</p>
        </div>

        <div className="grid grid-cols-2 md:grid-cols-4 gap-4 flex-1 max-w-4xl">
          <Card className="p-3 border-[#E5E0D9] bg-white flex flex-col shadow-xs">
            <span className="text-[10px] text-[#7B8794] font-bold uppercase tracking-wider">Today's Revenue</span>
            <span className="text-base font-extrabold text-[#16845B] mt-0.5">{formatVal(stats.revenue)}</span>
          </Card>
          <Card className="p-3 border-[#E5E0D9] bg-white flex flex-col shadow-xs">
            <span className="text-[10px] text-[#7B8794] font-bold uppercase tracking-wider">Tax Collected</span>
            <span className="text-base font-extrabold text-[#17202A] mt-0.5">{formatVal(stats.tax)}</span>
          </Card>
          <Card className="p-3 border-[#E5E0D9] bg-white flex flex-col shadow-xs">
            <span className="text-[10px] text-[#7B8794] font-bold uppercase tracking-wider">Discounts Applied</span>
            <span className="text-base font-extrabold text-[#C9533B] mt-0.5">{formatVal(stats.discount)}</span>
          </Card>
          <Card className="p-3 border-[#E5E0D9] bg-white flex flex-col shadow-xs">
            <span className="text-[10px] text-[#7B8794] font-bold uppercase tracking-wider">Avg Bill Value</span>
            <span className="text-base font-extrabold text-[#17202A] mt-0.5">{formatVal(stats.avgBill)}</span>
          </Card>
        </div>
      </div>

      <div className="relative z-10 border-b border-slate-800/40 pb-2">
        <Tabs 
          tabs={tabsList} 
          activeTabId={activeTab} 
          onTabChange={setActiveTab} 
        />
      </div>

      {isLoading ? (
        <div className="h-64 flex items-center justify-center">
          <LoadingSpinner label="Synching registers with database streams..." />
        </div>
      ) : (
        <div className="relative z-10">
          
          {/* TAB 1: BILLING QUEUE */}
          {activeTab === 'billing_queue' && (
            <div className="space-y-6">
              <div className="space-y-4">
                <div className="flex justify-between items-center">
                  <h2 className="text-xs font-bold text-slate-400 uppercase tracking-widest">Pending Bills & Requests</h2>
                  <Badge variant={pendingBillingQueue.length > 0 ? 'warning' : 'muted'}>
                    {pendingBillingQueue.length} Bills Waiting
                  </Badge>
                </div>

                {pendingBillingQueue.length === 0 ? (
                  <Card className="p-8 text-center border-dashed border-slate-850 bg-slate-900/10">
                    <p className="text-xs text-slate-500">No pending bills or dining completion requests right now.</p>
                  </Card>
                ) : (
                  <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
                    {pendingBillingQueue.map((item) => {
                      return (
                        <Card key={item.id} className="p-5 border-slate-800 bg-slate-900/35 hover:border-primary/40 transition-all flex flex-col justify-between h-52">
                          <div>
                            <div className="flex justify-between items-start">
                              <span className="text-lg font-display font-extrabold text-textPearl">Table {item.tableNumber}</span>
                              <Badge variant={item.elapsedMinutes > 10 ? 'danger' : 'warning'} className="animate-pulse">
                                {item.reason} ({item.elapsedMinutes === 0 ? 'Just now' : `${item.elapsedMinutes}m ago`})
                              </Badge>
                            </div>

                            <div className="mt-3 space-y-1 text-xs text-slate-400 font-medium">
                              <div className="flex justify-between">
                                <span>Order ID:</span>
                                <span className="font-mono text-slate-350">#{item.order.orderId.substring(0, 8)}</span>
                              </div>
                              <div className="flex justify-between">
                                <span>Bill Total:</span>
                                <span className="font-bold text-primary font-mono">{formatVal(item.total)}</span>
                              </div>
                              <div className="flex justify-between">
                                <span>Waiter:</span>
                                <span className="font-semibold text-textPearl">{item.waiterName}</span>
                              </div>
                            </div>
                          </div>

                          <div className="mt-4 flex gap-2">
                            <Button 
                              variant="secondary" 
                              size="sm" 
                              onClick={() => setViewingOrderDetails(item.order)}
                              className="flex-1 text-xs font-semibold py-2 border-slate-800 bg-slate-950 text-slate-300"
                            >
                              <Eye className="w-3.5 h-3.5 mr-1" />
                              View Order
                            </Button>
                            <Button 
                              variant="primary" 
                              size="sm" 
                              onClick={() => {
                                setCanonicalBillOrder(item.order);
                                setIsCanonicalBillOpen(true);
                              }}
                              className="flex-1 text-xs font-bold py-2 bg-[#C85A3F] hover:bg-[#A94332]"
                            >
                              <Receipt className="w-3.5 h-3.5 mr-1" />
                              Open Bill
                            </Button>
                          </div>
                        </Card>
                      );
                    })}
                  </div>
                )}
              </div>

              <div className="space-y-4 pt-4 border-t border-slate-850">
                <div className="flex justify-between items-center">
                  <h2 className="text-xs font-bold text-slate-450 uppercase tracking-widest">Paused / Held Checks</h2>
                  <Badge variant={heldBillsOrders.length > 0 ? 'warning' : 'muted'}>
                    {heldBillsOrders.length} Held Bills
                  </Badge>
                </div>

                {heldBillsOrders.length === 0 ? (
                  <Card className="p-8 text-center border-dashed border-slate-850 bg-slate-900/10">
                    <p className="text-xs text-slate-500">No paused/held check slips currently.</p>
                  </Card>
                ) : (
                  <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 gap-6">
                    {heldBillsOrders.map((order) => {
                      const elapsed = order.heldAt ? getElapsedMinutes(order.heldAt) : 0;
                      return (
                        <Card key={order.orderId} className="p-5 border-amber-500/20 bg-amber-950/5 hover:border-amber-500/40 transition-all flex flex-col justify-between h-48">
                          <div>
                            <div className="flex justify-between items-start">
                              <span className="text-lg font-display font-extrabold text-amber-400">Table {order.tableNumber}</span>
                              <Badge variant="warning">HELD ({elapsed}m)</Badge>
                            </div>
                            <div className="mt-3 space-y-1 text-xs text-slate-400">
                              <p className="italic text-slate-450">Reason: {order.holdReason}</p>
                              <p className="mt-2 text-[10px] text-slate-500">Items: {order.items.map(it => `${it.name} (${it.count})`).join(', ')}</p>
                            </div>
                          </div>

                          <div className="mt-4 flex gap-2">
                            <Button 
                              variant="secondary" 
                              size="sm" 
                              onClick={() => setViewingOrderDetails(order)}
                              className="flex-1 text-xs font-semibold py-2 border-slate-855 bg-slate-950 text-slate-300"
                            >
                              <Eye className="w-3.5 h-3.5 mr-1" />
                              View Items
                            </Button>
                            <Button 
                              variant="primary" 
                              size="sm" 
                              onClick={() => handleResumeBill(order)}
                              className="flex-1 text-xs font-bold py-2 bg-amber-500 hover:bg-amber-600 text-slate-950"
                            >
                              <Play className="w-3.5 h-3.5 mr-1 animate-pulse" />
                              Resume Bill
                            </Button>
                          </div>
                        </Card>
                      );
                    })}
                  </div>
                )}
              </div>

            </div>
          )}

          {/* TAB 2: OPEN BILLS */}
          {activeTab === 'open_bills' && (
            <div className="space-y-4">
              <div className="flex justify-between items-center">
                <h2 className="text-sm font-display font-extrabold text-textPearl uppercase tracking-widest">Ongoing Active Tables</h2>
                <Badge variant="primary">{openBillsOrders.length} Running Bills</Badge>
              </div>

              {openBillsOrders.length === 0 ? (
                <Card className="p-12 text-center border-dashed border-slate-850 bg-slate-900/10">
                  <Receipt className="w-12 h-12 text-slate-700 mx-auto mb-3" />
                  <p className="text-sm text-slate-400 font-bold">No active tables ordering right now.</p>
                </Card>
              ) : (
                <div className="grid grid-cols-1 md:grid-cols-2 lg:grid-cols-3 xl:grid-cols-4 gap-4">
                  {openBillsOrders.map((order) => {
                    const elapsed = getElapsedMinutes(order.createdAt);
                    return (
                      <Card 
                        key={order.orderId} 
                        className="p-4 border-slate-855 bg-slate-900/20 hover:bg-slate-900/40 hover:border-slate-800 transition-all text-left flex flex-col justify-between h-40 cursor-pointer"
                        onClick={() => {
                          setSelectedOrder(order);
                          setIsCheckoutOpen(true);
                          
                          setDiscountPercent(order.discountPercent || 0);
                          setDiscountFixed(0);
                          setDiscountType(order.discountType || 'percentage');
                          setPaymentMode('cash');
                          setCashAmount('');
                          setUpiAmount('');
                          setCardAmount('');
                          setWalletAmount('');
                        }}
                      >
                        <div>
                          <div className="flex justify-between items-center">
                            <span className="text-sm font-display font-extrabold text-textPearl">Table {order.tableNumber}</span>
                            <span className="text-[10px] text-slate-500">{elapsed}m active</span>
                          </div>
                          <p className="text-[11px] text-slate-400 mt-1 truncate">Customer: {order.customerName}</p>
                          <p className="text-[10px] text-slate-500 font-semibold mt-2">{order.items.length} items ordered</p>
                        </div>
                        <div className="flex justify-between items-center border-t border-slate-850/60 pt-2.5 mt-2">
                          <span className="text-xs text-slate-400">Current Subtotal:</span>
                          <span className="text-sm font-bold text-primary">{formatVal(order.total)}</span>
                        </div>
                      </Card>
                    );
                  })}
                </div>
              )}
            </div>
          )}

          {/* TAB 3: PAID BILLS */}
          {activeTab === 'paid_bills' && (
            <div className="space-y-4">
              <div className="flex flex-col md:flex-row justify-between gap-4">
                <h2 className="text-sm font-display font-extrabold text-textPearl uppercase tracking-widest self-center">Settled Invoice Records</h2>
                <div className="w-full md:w-80">
                  <SearchBar 
                    placeholder="Search invoice no, table..." 
                    value={searchQuery}
                    onSearchChange={setSearchQuery}
                  />
                </div>
              </div>

              {filteredPaidBills.length === 0 ? (
                <Card className="p-12 text-center border-dashed border-slate-850 bg-slate-900/10">
                  <FileText className="w-12 h-12 text-slate-700 mx-auto mb-3" />
                  <p className="text-sm text-slate-400 font-bold">No settled invoices found matching filters.</p>
                </Card>
              ) : (
                <Card className="p-0 overflow-hidden border-slate-850">
                  <div className="w-full overflow-x-auto">
                    <table className="w-full text-left text-xs text-slate-300">
                      <thead className="bg-slate-950/40 text-slate-550 font-bold uppercase tracking-wider border-b border-slate-850">
                        <tr>
                          <th className="p-3">Invoice No</th>
                          <th className="p-3">Table</th>
                          <th className="p-3">Client</th>
                          <th className="p-3">Settled Total</th>
                          <th className="p-3">Reprint Info</th>
                          <th className="p-3">Date</th>
                          <th className="p-3 text-center">Actions</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-850/60 font-medium">
                        {filteredPaidBills.map((order) => (
                          <tr key={order.orderId} className="hover:bg-slate-900/20">
                            <td className="p-3 font-mono font-bold text-textPearl">{order.invoiceNumber || '—'}</td>
                            <td className="p-3 font-bold text-primary">T-{order.tableNumber}</td>
                            <td className="p-3">{order.customerName}</td>
                            <td className="p-3 font-extrabold text-emerald-450">{formatVal(order.total)}</td>
                            <td className="p-3 text-slate-455">
                              {order.reprintCount ? (
                                <Badge variant="warning">Reprinted {order.reprintCount}x</Badge>
                              ) : (
                                <span className="text-[10px] text-slate-500">Original Only</span>
                              )}
                            </td>
                            <td className="p-3 text-slate-500">{formatTimestamp(order.paidAt || order.createdAt)}</td>
                            <td className="p-3 text-center">
                              <Button 
                                variant="ghost" 
                                size="sm"
                                onClick={() => {
                                  setSelectedOrder(order);
                                  setIsInvoicePreviewOpen(true);
                                }}
                                className="p-1 border border-slate-800 hover:border-slate-700 bg-slate-950 text-[10px] text-slate-300"
                              >
                                <FileText className="w-3.5 h-3.5 mr-1" />
                                View Invoice
                              </Button>
                            </td>
                          </tr>
                        ))}
                      </tbody>
                    </table>
                  </div>
                </Card>
              )}
            </div>
          )}

          {/* TAB 4: REFUNDS */}
          {activeTab === 'refunds' && (
            <div className="space-y-6">
              <div className="flex justify-between items-center border-b border-slate-800/40 pb-4">
                <div>
                  <h2 className="text-sm font-display font-extrabold text-textPearl uppercase tracking-widest">Returns & Adjustments Registry</h2>
                  <p className="text-[11px] text-slate-500 mt-0.5">Select settled invoice sheets below to void or issue partial or complete refunds.</p>
                </div>
                <Badge variant="danger">{refunds.length} Refunds Total</Badge>
              </div>

              <div className="grid grid-cols-1 lg:grid-cols-3 gap-6">
                <div className="lg:col-span-2 space-y-4">
                  <h3 className="text-xs font-bold text-slate-455 uppercase tracking-wider">Select Transaction for Refund</h3>
                  {paidBillsOrders.length === 0 ? (
                    <Card className="p-8 text-center bg-slate-900/10 border-dashed border-slate-850">
                      <p className="text-xs text-slate-500">No settled bills available to refund.</p>
                    </Card>
                  ) : (
                    <Card className="p-0 overflow-hidden border-slate-850">
                      <div className="max-h-96 overflow-y-auto divide-y divide-slate-850">
                        {paidBillsOrders.map((order) => (
                          <div 
                            key={order.orderId}
                            className="p-4 hover:bg-slate-900/20 flex flex-col md:flex-row justify-between items-start md:items-center gap-4 text-xs"
                          >
                            <div>
                              <div className="flex items-center gap-2">
                                <span className="font-bold text-textPearl font-mono">{order.invoiceNumber}</span>
                                <Badge variant="primary" className="text-[9px]">Table {order.tableNumber}</Badge>
                              </div>
                              <p className="text-[10px] text-slate-550 mt-1">Processed: {formatTimestamp(order.paidAt || order.createdAt)} · Waiter: {order.waiterName}</p>
                            </div>
                            <div className="flex items-center gap-4 self-stretch md:self-auto justify-between">
                              <span className="font-extrabold text-emerald-450 text-sm">{formatVal(order.total)}</span>
                              {order.paymentStatus === 'refunded' ? (
                                <Badge variant="danger">Refunded</Badge>
                              ) : order.paymentStatus === 'cancelled' ? (
                                <Badge variant="danger">Voided</Badge>
                              ) : (
                                <Button 
                                  variant="outline" 
                                  size="sm"
                                  onClick={() => {
                                    if (!isAuthorizedOwner) {
                                      toast.error('Only authorized Owners may issue refunds.');
                                      return;
                                    }
                                    setRefundTargetOrder(order);
                                    setRefundType('full');
                                    setRefundAmountInput('');
                                    setRefundReason('');
                                    setIsRefundModalOpen(true);
                                  }}
                                  className="text-[10px] py-1 border-red-500/20 hover:border-red-500 bg-red-500/5 hover:bg-red-500/10 text-red-400 font-bold"
                                >
                                  Process Refund
                                </Button>
                              )}
                            </div>
                          </div>
                        ))}
                      </div>
                    </Card>
                  )}
                </div>

                <div className="space-y-4">
                  <h3 className="text-xs font-bold text-slate-455 uppercase tracking-wider">Refund History</h3>
                  {refunds.length === 0 ? (
                    <Card className="p-8 text-center bg-slate-900/10 border-dashed border-slate-850">
                      <p className="text-xs text-slate-500">No return logs recorded today.</p>
                    </Card>
                  ) : (
                    <div className="space-y-3 max-h-96 overflow-y-auto pr-1">
                      {refunds.map((ref) => (
                        <Card key={ref.id} className="p-3 border-slate-850 bg-slate-955/20 text-[11px] space-y-2">
                          <div className="flex justify-between items-center">
                            <span className="font-mono font-bold text-textPearl">{ref.invoiceNumber}</span>
                            <Badge variant={ref.refundType === 'void' ? 'danger' : 'warning'} className="text-[9px] uppercase">
                              {ref.refundType}
                            </Badge>
                          </div>
                          <div className="flex justify-between text-slate-550">
                            <span>Returned:</span>
                            <span className="font-bold text-red-400">-{formatVal(ref.refundAmount)}</span>
                          </div>
                          <p className="text-[10px] text-slate-450 italic bg-slate-900/40 p-2 rounded border border-slate-855">Reason: {ref.reason}</p>
                          <div className="text-[9px] text-slate-500 flex justify-between">
                            <span>By: {ref.approvedByName}</span>
                            <span>{new Date(ref.refundedAt).toLocaleDateString()}</span>
                          </div>
                        </Card>
                      ))}
                    </div>
                  )}
                </div>
              </div>
            </div>
          )}

          {/* TAB 5: TRANSACTIONS */}
          {activeTab === 'transactions' && (
            <div className="space-y-4">
              <h2 className="text-sm font-display font-extrabold text-textPearl uppercase tracking-widest">Operational Cash Register Logs</h2>
              {transactions.length === 0 ? (
                <Card className="p-12 text-center border-dashed border-slate-855 bg-slate-900/10">
                  <Receipt className="w-12 h-12 text-slate-700 mx-auto mb-3" />
                  <p className="text-sm text-slate-400 font-bold">No active transactions found.</p>
                </Card>
              ) : (
                <Card className="p-0 overflow-hidden border-slate-855">
                  <div className="w-full overflow-x-auto">
                    <table className="w-full text-left text-xs text-slate-300">
                      <thead className="bg-slate-950/40 text-slate-550 font-bold uppercase tracking-wider border-b border-slate-855">
                        <tr>
                          <th className="p-3">Invoice No</th>
                          <th className="p-3">Table</th>
                          <th className="p-3">Waiter</th>
                          <th className="p-3">Total Sum</th>
                          <th className="p-3">Payments Breakdown</th>
                          <th className="p-3">Date</th>
                          <th className="p-3">Cashier</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-850/60 font-medium">
                        {transactions.map((tr) => {
                          const methods = tr.paymentMethods || {};
                          const parts = [];
                          if (methods.cash) parts.push(`Cash: ${formatVal(methods.cash)}`);
                          if (methods.upi) parts.push(`UPI: ${formatVal(methods.upi)}`);
                          if (methods.card) parts.push(`Card: ${formatVal(methods.card)}`);
                          if (methods.wallet) parts.push(`Wallet: ${formatVal(methods.wallet)}`);
                          
                          return (
                            <tr key={tr.id} className="hover:bg-slate-900/20">
                              <td className="p-3 font-mono font-bold text-textPearl">{tr.invoiceNumber}</td>
                              <td className="p-3 text-primary font-bold">Table {tr.tableNumber}</td>
                              <td className="p-3">{tr.waiterName}</td>
                              <td className="p-3 font-extrabold text-emerald-450">{formatVal(tr.total)}</td>
                              <td className="p-3 text-[10px] text-slate-455 leading-relaxed max-w-xs truncate">
                                {parts.join(' + ') || 'Settled'}
                              </td>
                              <td className="p-3 text-slate-500">{formatTimestamp(tr.createdAt)}</td>
                              <td className="p-3 font-semibold text-slate-350">{tr.processedByName}</td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                </Card>
              )}
            </div>
          )}

          {/* TAB 6: SHIFT REPORTS */}
          {activeTab === 'shift_reports' && (
            <div className="space-y-4">
              <h2 className="text-sm font-display font-extrabold text-textPearl uppercase tracking-widest">Historical Shift Reports</h2>
              {shifts.length === 0 ? (
                <Card className="p-12 text-center border-dashed border-slate-850 bg-slate-900/10">
                  <Receipt className="w-12 h-12 text-slate-700 mx-auto mb-3" />
                  <p className="text-sm text-slate-400 font-bold">No shifts have been run on this branch yet.</p>
                </Card>
              ) : (
                <Card className="p-0 overflow-hidden border-slate-855">
                  <div className="w-full overflow-x-auto">
                    <table className="w-full text-left text-xs text-slate-300">
                      <thead className="bg-slate-955/40 text-slate-550 font-bold uppercase tracking-wider border-b border-slate-855">
                        <tr>
                          <th className="p-3">Shift Opened</th>
                          <th className="p-3">Shift Closed</th>
                          <th className="p-3">Operator</th>
                          <th className="p-3">Opening Cash</th>
                          <th className="p-3">Expected Cash</th>
                          <th className="p-3">Closing Cash</th>
                          <th className="p-3">Difference</th>
                          <th className="p-3">Status</th>
                          <th className="p-3 text-center">Report</th>
                        </tr>
                      </thead>
                      <tbody className="divide-y divide-slate-855/60 font-medium">
                        {shifts.map((s) => {
                          const isClosed = s.status === 'closed';
                          const diff = s.difference ?? 0;
                          const isDiffZero = diff === 0;

                          return (
                            <tr key={s.id} className="hover:bg-slate-900/20">
                              <td className="p-3">{formatTimestamp(s.openingTime)}</td>
                              <td className="p-3">{s.closingTime ? formatTimestamp(s.closingTime) : '—'}</td>
                              <td className="p-3">{s.openedByName}</td>
                              <td className="p-3">{formatVal(s.openingCash)}</td>
                              <td className="p-3">{isClosed ? formatVal(s.expectedClosingCash) : '—'}</td>
                              <td className="p-3">{isClosed && s.actualClosingCash !== undefined ? formatVal(s.actualClosingCash) : '—'}</td>
                              <td className={`p-3 font-bold ${isClosed ? (isDiffZero ? 'text-emerald-450' : diff < 0 ? 'text-red-400' : 'text-amber-400') : 'text-slate-500'}`}>
                                {isClosed ? `${diff > 0 ? '+' : ''}${formatVal(diff)}` : '—'}
                              </td>
                              <td className="p-3">
                                <Badge variant={isClosed ? 'muted' : 'warning'}>
                                  {s.status.toUpperCase()}
                                </Badge>
                              </td>
                              <td className="p-3 text-center">
                                <Button 
                                  variant="ghost" 
                                  size="sm"
                                  onClick={() => setSelectedShiftReport(s)}
                                  className="p-1 border border-slate-800 hover:border-slate-700 bg-slate-950 text-[10px]"
                                >
                                  View Detailed
                                </Button>
                              </td>
                            </tr>
                          );
                        })}
                      </tbody>
                    </table>
                  </div>
                </Card>
              )}
            </div>
          )}

          {/* TAB 7: SALES SUMMARY */}
          {activeTab === 'sales_summary' && (
            <div className="space-y-6">
              <div className="grid grid-cols-1 md:grid-cols-3 gap-6">
                <Card className="p-5 border-[#E5E0D9] bg-white shadow-sm space-y-4">
                  {(() => {
                    let cash = 0, upi = 0, card = 0, wallet = 0;
                    transactions.forEach(t => {
                      const m = t.paymentMethods || {};
                      const mTotal = (m.cash || 0) + (m.upi || 0) + (m.card || 0) + (m.wallet || 0);
                      if (mTotal > 0) {
                        cash += m.cash || 0;
                        upi += m.upi || 0;
                        card += m.card || 0;
                        wallet += m.wallet || 0;
                      } else {
                        const amt = Number(t.total || t.amount || 0);
                        const pm = String(t.paymentMethod || '').toLowerCase();
                        if (pm.includes('upi')) upi += amt;
                        else if (pm.includes('card')) card += amt;
                        else if (pm.includes('wallet')) wallet += amt;
                        else cash += amt;
                      }
                    });
                    const rawTotal = cash + upi + card + wallet;
                    const total = rawTotal || 1;
                    const paymentModes = [
                      {
                        key: 'cash',
                        label: 'Cash',
                        amount: cash,
                        icon: DollarSign,
                        iconClass: 'text-emerald-600',
                        iconBg: 'bg-emerald-50 border-emerald-200',
                        trackBg: 'bg-emerald-50 border border-emerald-200/70',
                        barBg: 'bg-gradient-to-r from-emerald-500 to-teal-500',
                        badgeClass: 'bg-emerald-50 text-emerald-700 border-emerald-200'
                      },
                      {
                        key: 'upi',
                        label: 'UPI',
                        amount: upi,
                        icon: Smartphone,
                        iconClass: 'text-sky-600',
                        iconBg: 'bg-sky-50 border-sky-200',
                        trackBg: 'bg-sky-50 border border-sky-200/70',
                        barBg: 'bg-gradient-to-r from-sky-500 to-blue-500',
                        badgeClass: 'bg-sky-50 text-sky-700 border-sky-200'
                      },
                      {
                        key: 'card',
                        label: 'Credit/Debit Card',
                        amount: card,
                        icon: CreditCard,
                        iconClass: 'text-amber-600',
                        iconBg: 'bg-amber-50 border-amber-200',
                        trackBg: 'bg-amber-50 border border-amber-200/70',
                        barBg: 'bg-gradient-to-r from-amber-400 to-orange-500',
                        badgeClass: 'bg-amber-50 text-amber-700 border-amber-200'
                      },
                      {
                        key: 'wallet',
                        label: 'Digital Wallets',
                        amount: wallet,
                        icon: Wallet,
                        iconClass: 'text-violet-600',
                        iconBg: 'bg-violet-50 border-violet-200',
                        trackBg: 'bg-violet-50 border border-violet-200/70',
                        barBg: 'bg-gradient-to-r from-violet-500 to-purple-500',
                        badgeClass: 'bg-violet-50 text-violet-700 border-violet-200'
                      }
                    ];

                    return (
                      <>
                        <div className="flex items-start justify-between gap-2">
                          <div>
                            <h3 className="font-display font-bold text-xs text-[#6B726E] uppercase tracking-widest">Payments Distribution</h3>
                            <p className="text-[11px] text-[#848C88] mt-0.5">Summary of settled payment modes.</p>
                          </div>
                          <span className="px-2.5 py-1 rounded-full bg-[#FAF8F4] border border-[#E5E0D9] text-[11px] font-bold text-[#18201D] shrink-0">
                            {formatVal(rawTotal)}
                          </span>
                        </div>

                        <div className="w-full h-3 rounded-full bg-[#F4F1EA] border border-[#E5E0D9] p-0.5 flex gap-0.5 overflow-hidden">
                          {rawTotal > 0 ? (
                            paymentModes.map((mode) => {
                              const pct = (mode.amount / total) * 100;
                              if (pct <= 0) return null;
                              return (
                                <div
                                  key={mode.key}
                                  className={`${mode.barBg} h-full rounded-full transition-all duration-500`}
                                  style={{ width: `${pct}%` }}
                                  title={`${mode.label}: ${formatVal(mode.amount)} (${Math.round(pct)}%)`}
                                />
                              );
                            })
                          ) : (
                            <div className="w-full h-full rounded-full bg-[#E5E0D9]/60" />
                          )}
                        </div>

                        <div className="space-y-3.5 text-xs">
                          {paymentModes.map((mode) => {
                            const Icon = mode.icon;
                            const pctExact = rawTotal > 0 ? (mode.amount / total) * 100 : 0;
                            const pctRounded = Math.round(pctExact);
                            return (
                              <div key={mode.key} className="space-y-1.5">
                                <div className="flex items-center justify-between gap-2 font-semibold text-[#18201D]">
                                  <span className="flex items-center gap-2">
                                    <span className={`w-6 h-6 rounded-lg border flex items-center justify-center ${mode.iconBg}`}>
                                      <Icon className={`w-3.5 h-3.5 ${mode.iconClass}`} />
                                    </span>
                                    <span>{mode.label}</span>
                                  </span>
                                  <span className="flex items-center gap-1.5">
                                    <span className="font-bold text-[#18201D]">{formatVal(mode.amount)}</span>
                                    <span className={`px-1.5 py-0.5 rounded-full border text-[10px] font-bold ${mode.badgeClass}`}>
                                      {pctRounded}%
                                    </span>
                                  </span>
                                </div>
                                <div className={`w-full h-2 rounded-full overflow-hidden ${mode.trackBg}`}>
                                  <div
                                    className={`${mode.barBg} h-full rounded-full transition-all duration-500`}
                                    style={{ width: `${pctExact}%` }}
                                  />
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      </>
                    );
                  })()}
                </Card>

                <Card className="p-5 border-[#E5E0D9] bg-white shadow-sm space-y-4">
                  {(() => {
                    const slotPalette = [
                      { bar: 'bg-gradient-to-r from-emerald-400 to-teal-500', track: 'bg-emerald-50/80 border-emerald-200/70', pill: 'text-emerald-700 bg-emerald-100/80' },
                      { bar: 'bg-gradient-to-r from-sky-400 to-blue-500', track: 'bg-sky-50/80 border-sky-200/70', pill: 'text-sky-700 bg-sky-100/80' },
                      { bar: 'bg-gradient-to-r from-indigo-400 to-violet-500', track: 'bg-indigo-50/80 border-indigo-200/70', pill: 'text-indigo-700 bg-indigo-100/80' },
                      { bar: 'bg-gradient-to-r from-amber-400 to-orange-500', track: 'bg-amber-50/80 border-amber-200/70', pill: 'text-amber-700 bg-amber-100/80' },
                      { bar: 'bg-gradient-to-r from-rose-400 to-pink-500', track: 'bg-rose-50/80 border-rose-200/70', pill: 'text-rose-700 bg-rose-100/80' },
                      { bar: 'bg-gradient-to-r from-[#D96240] to-red-500', track: 'bg-orange-50/80 border-orange-200/70', pill: 'text-[#B84D30] bg-orange-100/80' },
                      { bar: 'bg-gradient-to-r from-purple-500 to-fuchsia-500', track: 'bg-purple-50/80 border-purple-200/70', pill: 'text-purple-700 bg-purple-100/80' },
                      { bar: 'bg-gradient-to-r from-cyan-500 to-teal-500', track: 'bg-cyan-50/80 border-cyan-200/70', pill: 'text-cyan-700 bg-cyan-100/80' }
                    ];
                    const hoursArray = Array.from({ length: 8 }, (_, i) => 9 + i * 2);
                    const counts = hoursArray.map((h, idx) => {
                      const endHour = (h + 2) % 24;
                      const matchCount = transactions.filter(t => {
                        const rawCreated = t.createdAt;
                        const date = typeof rawCreated?.toDate === 'function' ? rawCreated.toDate() : new Date(rawCreated);
                        if (!date || isNaN(date.getTime())) return false;
                        const hour = date.getHours();
                        if (h === 23) return hour === 23 || hour === 0;
                        return hour >= h && hour < h + 2;
                      }).length;
                      const endLabel = endHour === 1 ? '01:00' : `${endHour}:00`;
                      return {
                        hourLabel: `${h}:00 - ${endLabel}`,
                        count: matchCount,
                        palette: slotPalette[idx % slotPalette.length]
                      };
                    });
                    const maxRaw = Math.max(...counts.map(c => c.count), 0);
                    const maxCount = Math.max(maxRaw, 1);
                    const peakSlot = maxRaw > 0 ? counts.find(c => c.count === maxRaw) : null;

                    return (
                      <>
                        <div className="flex items-start justify-between gap-2">
                          <div>
                            <h3 className="font-display font-bold text-xs text-[#6B726E] uppercase tracking-widest">Peak Billing Times</h3>
                            <p className="text-[11px] text-[#848C88] mt-0.5">Transactions clustered in 2-hour windows.</p>
                          </div>
                          {peakSlot && (
                            <span className="px-2.5 py-1 rounded-full bg-[#FDF3EE] border border-[#F5D6C8] text-[10px] font-bold text-[#D96240] shrink-0">
                              Peak: {peakSlot.hourLabel}
                            </span>
                          )}
                        </div>

                        <div className="space-y-2.5 text-xs">
                          {counts.map((c, i) => {
                            const widthPct = c.count > 0 ? Math.max((c.count / maxCount) * 100, 10) : 0;
                            return (
                              <div key={i} className="flex items-center gap-2.5">
                                <span className="text-[11px] text-[#5C6460] font-semibold w-24 shrink-0 tabular-nums">{c.hourLabel}</span>
                                <div className={`flex-1 h-6 rounded-lg border overflow-hidden relative flex items-center ${c.palette.track}`}>
                                  {widthPct > 0 && (
                                    <div
                                      className={`${c.palette.bar} h-full rounded-md transition-all duration-500`}
                                      style={{ width: `${widthPct}%` }}
                                    />
                                  )}
                                  <span
                                    className={`text-[10px] font-bold px-2 py-0.5 rounded-md absolute right-1.5 ${
                                      c.count > 0 ? c.palette.pill : 'text-[#848C88]'
                                    }`}
                                  >
                                    {c.count} {c.count === 1 ? 'bill' : 'bills'}
                                  </span>
                                </div>
                              </div>
                            );
                          })}
                        </div>
                      </>
                    );
                  })()}
                </Card>

                <Card className="p-5 border-[#E5E0D9] bg-white shadow-sm flex flex-col justify-between">
                  <div className="space-y-4">
                    <div>
                      <h3 className="font-display font-bold text-xs text-[#6B726E] uppercase tracking-widest">Turnaround Performance</h3>
                      <p className="text-[11px] text-[#848C88] mt-0.5">Averages across billing requests today.</p>
                    </div>

                    <div className="space-y-3 text-xs font-semibold">
                      <div className="flex items-center justify-between py-1.5 border-b border-[#F2EFEA]">
                        <span className="text-[#5C6460]">Avg Service Waiter Handoff:</span>
                        <span className="px-2 py-0.5 rounded-full bg-sky-50 border border-sky-200 text-sky-700 font-bold">4.2 min avg</span>
                      </div>
                      <div className="flex items-center justify-between py-1.5 border-b border-[#F2EFEA]">
                        <span className="text-[#5C6460]">Checkout Response Time:</span>
                        <span className="px-2 py-0.5 rounded-full bg-amber-50 border border-amber-200 text-amber-700 font-bold">3.5 min avg</span>
                      </div>
                      <div className="flex items-center justify-between py-1.5 border-b border-[#F2EFEA]">
                        <span className="text-[#5C6460]">Today's Total Cashiers:</span>
                        <span className="px-2 py-0.5 rounded-full bg-violet-50 border border-violet-200 text-violet-700 font-bold">1 active</span>
                      </div>
                      <div className="flex items-center justify-between py-1.5">
                        <span className="text-[#5C6460]">Invoice Settled count:</span>
                        <span className="px-2.5 py-0.5 rounded-full bg-emerald-50 border border-emerald-200 text-emerald-700 font-bold">{stats.paidCount} settles</span>
                      </div>
                    </div>
                  </div>

                  <div className="p-3 bg-[#FDF3EE] border border-[#F5D6C8] rounded-xl mt-4 flex items-center space-x-2 text-[11px] font-medium text-[#B84D30]">
                    <Sparkles className="w-3.5 h-3.5 shrink-0 text-[#D96240]" />
                    <span>Real-time analytical summaries prepared for future BI module.</span>
                  </div>
                </Card>
              </div>
            </div>
          )}

        </div>
      )}

      {/* SHIFTS DETAILED REPORT OVERLAY */}
      <Modal
        isOpen={selectedShiftReport !== null}
        onClose={() => setSelectedShiftReport(null)}
        title="Shift Closing Report Sheet"
        size="md"
      >
        {selectedShiftReport && (
          <div className="space-y-4 text-left text-xs font-mono text-[#18201D]">
            <div className="border-b border-[#E5E0D9] pb-3 text-center">
              <h3 className="font-bold text-[#18201D] text-sm">SHIFT REPORT SUMMARY</h3>
              <p className="text-[10px] text-[#52606D] mt-1">Date: {new Date(selectedShiftReport.openingTime).toLocaleDateString()}</p>
              <p className="text-[10px] text-[#52606D]">Operator: {selectedShiftReport.operator}</p>
            </div>

            <div className="space-y-2 border-b border-[#E5E0D9] pb-3 text-[#52606D]">
              <div className="flex justify-between">
                <span>Shift Status:</span>
                <span className="font-bold uppercase text-[#C9533B]">{selectedShiftReport.status}</span>
              </div>
              <div className="flex justify-between">
                <span>Opening Time:</span>
                <span className="text-[#18201D]">{formatTimestamp(selectedShiftReport.openingTime)}</span>
              </div>
              {selectedShiftReport.closingTime && (
                <div className="flex justify-between">
                  <span>Closing Time:</span>
                  <span className="text-[#18201D]">{formatTimestamp(selectedShiftReport.closingTime)}</span>
                </div>
              )}
            </div>

            <div className="space-y-1.5 border-b border-[#E5E0D9] pb-3">
              <div className="flex justify-between font-bold text-[#18201D] mb-1">
                <span>PAYMENT METRICS</span>
                <span>TOTALS</span>
              </div>
              <div className="flex justify-between">
                <span>Opening Cash:</span>
                <span>{formatVal(selectedShiftReport.openingCash)}</span>
              </div>
              <div className="flex justify-between text-[#18201D]">
                <span>Cash Sales:</span>
                <span>+{formatVal(selectedShiftReport.cashSales)}</span>
              </div>
              <div className="flex justify-between">
                <span>UPI Sales:</span>
                <span>{formatVal(selectedShiftReport.upiSales)}</span>
              </div>
              <div className="flex justify-between">
                <span>Card Sales:</span>
                <span>{formatVal(selectedShiftReport.cardSales)}</span>
              </div>
              <div className="flex justify-between">
                <span>Wallet Payments:</span>
                <span>{formatVal(selectedShiftReport.walletSales)}</span>
              </div>
              <div className="flex justify-between text-red-600">
                <span>Refunds Settled:</span>
                <span>-{formatVal(selectedShiftReport.totalRefunds)}</span>
              </div>
              <div className="flex justify-between text-red-600">
                <span>Discounts Issued:</span>
                <span>-{formatVal(selectedShiftReport.totalDiscounts)}</span>
              </div>
              <div className="flex justify-between text-amber-700">
                <span>Complimentary Value:</span>
                <span>{formatVal(selectedShiftReport.totalComplimentaryValue)}</span>
              </div>
            </div>

            {selectedShiftReport.status === 'closed' && (
              <div className="p-3 bg-[#FAF8F4] border border-[#E5E0D9] rounded-xl space-y-1.5 font-bold">
                <div className="flex justify-between text-[#52606D]">
                  <span>Expected Cash Balance:</span>
                  <span>{formatVal(selectedShiftReport.expectedClosingCash)}</span>
                </div>
                <div className="flex justify-between text-[#18201D]">
                  <span>Actual Cash Drawer Total:</span>
                  <span>{formatVal(selectedShiftReport.actualClosingCash || 0)}</span>
                </div>
                {selectedShiftReport.difference !== undefined && (
                  <div className="flex justify-between text-sm">
                    <span>Discrepancy:</span>
                    <span className={selectedShiftReport.difference === 0 ? 'text-[#059669]' : selectedShiftReport.difference < 0 ? 'text-red-600' : 'text-amber-700'}>
                      {selectedShiftReport.difference > 0 ? '+' : ''}{formatVal(selectedShiftReport.difference)}
                    </span>
                  </div>
                )}
              </div>
            )}

            <Button 
              onClick={() => setSelectedShiftReport(null)}
              className="w-full py-2.5 font-bold bg-[#C9533B] hover:bg-[#A94332] text-white"
            >
              Close Shift Summary
            </Button>
          </div>
        )}
      </Modal>

      {/* MODAL 1: VIEW ORDER DETAILS */}
      <Modal
        isOpen={viewingOrderDetails !== null}
        onClose={() => setViewingOrderDetails(null)}
        title={`Review Order #${viewingOrderDetails?.orderId.substring(0, 8) || ''}`}
      >
        {viewingOrderDetails && (
          <div className="space-y-4 text-left">
            <div className="flex justify-between text-xs text-slate-400 bg-slate-950/40 p-3 rounded-xl border border-slate-850">
              <div>
                <p>Table Number: <span className="font-bold text-primary">T-{viewingOrderDetails.tableNumber}</span></p>
                <p className="mt-1">Diner: <span className="font-semibold text-textPearl">{viewingOrderDetails.customerName}</span></p>
              </div>
              <div className="text-right">
                <p>Waiter: <span className="font-semibold text-textPearl">{viewingOrderDetails.waiterName || '—'}</span></p>
                <p className="mt-1">Date: <span>{new Date(viewingOrderDetails.createdAt).toLocaleTimeString()}</span></p>
              </div>
            </div>

            <div className="space-y-2 border-t border-slate-850 pt-3">
              <p className="text-[10px] text-slate-500 font-bold uppercase tracking-wider">Ordered items check</p>
              <div className="divide-y divide-slate-855 max-h-60 overflow-y-auto">
                {viewingOrderDetails.items.map((item) => (
                  <div key={item.itemId} className="flex justify-between py-2 text-xs">
                    <div>
                      <span className="font-semibold text-textPearl">{item.name}</span>
                      {item.isComplimentary && (
                        <span className="ml-2 text-[9px] bg-amber-500/10 text-amber-400 px-1.5 py-0.5 rounded font-bold uppercase">Complimentary</span>
                      )}
                      <span className="text-[10px] text-slate-500 block">Unit: {formatVal(item.pricePerUnit)}</span>
                    </div>
                    <span className="font-bold text-slate-350">x {item.count}</span>
                  </div>
                ))}
              </div>
            </div>

            <div className="border-t border-slate-850 pt-3 flex justify-between items-center text-xs">
              <span className="text-slate-450 font-bold">Estimated Total:</span>
              <span className="font-extrabold text-sm text-emerald-455">{formatVal(viewingOrderDetails.total)}</span>
            </div>

            <Button 
              onClick={() => setViewingOrderDetails(null)} 
              className="w-full mt-2"
            >
              Done Review
            </Button>
          </div>
        )}
      </Modal>

      {/* MODAL 2: INTERACTIVE CHECKOUT OPEN BILL WORKSPACE */}
      <Modal
        isOpen={isCheckoutOpen}
        onClose={() => setIsCheckoutOpen(false)}
        title={`Checkout Desk — Table ${selectedOrder?.tableNumber || ''}`}
        size="4xl"
      >
        {selectedOrder && (
          <div className="grid grid-cols-1 lg:grid-cols-12 gap-6 text-left text-xs">
            
            {/* Left Column: Ordered Items Checklist */}
            <div className="lg:col-span-7 space-y-4 min-w-0">
              <div className="flex justify-between items-center">
                <span className="text-[11px] text-[#52606D] font-bold uppercase tracking-wider">Ordered Items Checklist</span>
                <Badge variant="primary">{selectedOrder.items.length} items</Badge>
              </div>

              <div className="border border-[#E5E0D9] bg-[#FAF8F4] rounded-2xl divide-y divide-[#E5E0D9] max-h-[380px] overflow-y-auto overflow-x-hidden">
                {selectedOrder.items.map((item) => (
                  <div key={item.itemId} className="p-3.5 space-y-2.5 bg-white/70 hover:bg-white transition-colors">
                    <div className="flex items-start justify-between gap-3">
                      <div className="min-w-0 flex-1">
                        <div className="flex flex-wrap items-center gap-1.5">
                          <span className="font-bold text-sm text-[#18201D] leading-snug break-words">{item.name}</span>
                          {item.isComplimentary && (
                            <Badge variant="warning" className="text-[9px] tracking-wider uppercase font-bold py-0.5">COMPLIMENTARY</Badge>
                          )}
                        </div>
                        <span className="text-[11px] text-[#64748B] block mt-0.5">{formatVal(item.pricePerUnit)} each</span>
                      </div>

                      <div className="text-right shrink-0">
                        <span className={`font-bold text-sm tabular-nums ${item.isComplimentary ? 'line-through text-[#94A3B8] text-xs' : 'text-[#18201D]'}`}>
                          {formatVal(item.pricePerUnit * item.count)}
                        </span>
                        {item.isComplimentary && (
                          <span className="block text-[11px] font-bold text-[#059669] tabular-nums">{formatVal(0)}</span>
                        )}
                      </div>
                    </div>

                    <div className="flex items-center justify-between gap-2 pt-0.5">
                      <div className="inline-flex items-center gap-1.5 bg-[#FAF8F4] border border-[#E5E0D9] rounded-xl px-1.5 py-1">
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => handleModifyQuantity(item, -1)}
                          className="h-7 w-7 p-0 rounded-lg text-[#52606D] hover:text-red-600 hover:bg-red-50"
                          disabled={item.isComplimentary}
                          title="Decrease quantity"
                        >
                          <Minus className="w-3.5 h-3.5" />
                        </Button>
                        <span className="font-mono font-bold text-xs text-[#18201D] w-7 text-center tabular-nums">{item.count}</span>
                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => handleModifyQuantity(item, 1)}
                          className="h-7 w-7 p-0 rounded-lg text-[#52606D] hover:text-emerald-600 hover:bg-emerald-50"
                          disabled={item.isComplimentary}
                          title="Increase quantity"
                        >
                          <Plus className="w-3.5 h-3.5" />
                        </Button>
                      </div>

                      <div className="flex items-center gap-1.5">
                        {isAuthorizedOwner && (
                          <Button
                            variant="ghost"
                            size="sm"
                            onClick={() => {
                              if (item.isComplimentary) {
                                toast.error('Item is already complimentary.');
                                return;
                              }
                              setComplimentaryItemTarget(item);
                              setComplimentaryReason('');
                              setIsComplimentaryModalOpen(true);
                            }}
                            className={`h-8 px-2.5 rounded-lg border text-[11px] font-semibold ${
                              item.isComplimentary
                                ? 'border-amber-300 bg-amber-50 text-amber-700'
                                : 'border-[#E5E0D9] bg-white text-[#52606D] hover:text-amber-700 hover:bg-amber-50'
                            }`}
                            title="Mark complimentary"
                            disabled={item.isComplimentary}
                          >
                            <Gift className="w-3.5 h-3.5 mr-1" />
                            <span>Comp</span>
                          </Button>
                        )}

                        <Button
                          variant="ghost"
                          size="sm"
                          onClick={() => handleRemoveItem(item)}
                          className="h-8 w-8 p-0 rounded-lg border border-[#E5E0D9] bg-white text-[#64748B] hover:text-red-600 hover:bg-red-50"
                          disabled={item.isComplimentary}
                          title="Remove item"
                        >
                          <Trash2 className="w-3.5 h-3.5" />
                        </Button>
                      </div>
                    </div>
                  </div>
                ))}
              </div>

              <div className="px-3.5 py-2.5 bg-[#FAF8F4] border border-[#E5E0D9] rounded-xl flex justify-between items-center text-[11px] text-[#52606D]">
                <span>Add item to active order (POS)</span>
                <span className="px-2.5 py-0.5 rounded-full bg-[#1E293B] text-white text-[10px] font-bold">Future Ready</span>
              </div>
            </div>

            {/* Right Column: Discounts, Totals, Settlement */}
            <div className="lg:col-span-5 space-y-4 lg:border-l lg:border-[#E5E0D9] lg:pl-6 min-w-0">
              
              <div className="space-y-2.5">
                <span className="text-[11px] text-[#52606D] font-bold uppercase tracking-wider block">Apply Discount Offer</span>
                <div className="grid grid-cols-3 gap-2">
                  <Button 
                    variant={discountType === 'percentage' && discountPercent === 10 ? 'primary' : 'outline'}
                    size="sm"
                    onClick={() => handleDiscountChange('percentage', 10)}
                    className="text-xs py-2 border-[#E5E0D9] whitespace-nowrap font-semibold"
                  >
                    10% Off
                  </Button>
                  <Button 
                    variant={discountType === 'percentage' && discountPercent === 20 ? 'primary' : 'outline'}
                    size="sm"
                    onClick={() => handleDiscountChange('percentage', 20)}
                    className="text-xs py-2 border-[#E5E0D9] whitespace-nowrap font-semibold"
                  >
                    20% Off
                  </Button>
                  <Button 
                    variant={discountType === 'staff' ? 'primary' : 'outline'}
                    size="sm"
                    onClick={() => handleDiscountChange('staff', 15)}
                    className="text-xs py-2 border-[#E5E0D9] whitespace-nowrap font-semibold"
                  >
                    Staff (15%)
                  </Button>
                </div>
                
                <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5">
                  <Select
                    options={[
                      { value: 'none', label: 'Custom Discount...' },
                      { value: 'percentage-custom', label: 'Custom Percent' },
                      { value: 'fixed', label: 'Fixed Cash Amount' },
                      { value: 'manager', label: 'Manager Special' }
                    ]}
                    value={
                      discountType === 'percentage' && discountPercent > 0 && discountPercent !== 10 && discountPercent !== 20
                        ? 'percentage-custom'
                        : (discountType === 'percentage' && discountPercent === 0 ? 'none' : discountType)
                    }
                    onChange={(e) => {
                      const val = e.target.value;
                      if (val === 'percentage-custom') {
                        const customPct = parseFloat(prompt('Enter discount percentage (1-100):') || '0');
                        if (customPct > 0) handleDiscountChange('percentage', customPct);
                      } else if (val === 'fixed') {
                        const customCash = parseFloat(prompt(`Enter discount value (${currencySymbol}):`) || '0');
                        if (customCash > 0) handleDiscountChange('fixed', customCash);
                      } else if (val === 'manager') {
                        handleDiscountChange('manager', 25);
                      } else if (val === 'none') {
                        setDiscountType('percentage');
                        setDiscountPercent(0);
                        setDiscountFixed(0);
                      }
                    }}
                    className="px-3 py-2 text-xs border-[#E5E0D9]"
                  />
                  <Input 
                    placeholder="Coupon Code" 
                    value={couponCode}
                    onChange={(e) => {
                      setCouponCode(e.target.value.toUpperCase());
                      setDiscountType('coupon');
                    }}
                    className="px-3 py-2 text-xs"
                  />
                </div>
              </div>

              <div className="bg-[#FAF8F4] border border-[#E5E0D9] rounded-2xl p-4 space-y-2 font-medium">
                <div className="flex justify-between text-xs text-[#52606D]">
                  <span>Subtotal:</span>
                  <span className="text-[#18201D] font-bold tabular-nums">{formatVal(orderSubtotal)}</span>
                </div>
                
                {complimentaryValueTotal > 0 && (
                  <div className="flex justify-between text-amber-700 text-[11px]">
                    <span>Complimentary Value (Audited):</span>
                    <span className="tabular-nums font-semibold">-{formatVal(complimentaryValueTotal)}</span>
                  </div>
                )}

                {discountAmount > 0 && (
                  <div className="flex justify-between text-red-600 text-xs">
                    <span>Discount ({discountType === 'percentage' ? `${discountPercent}%` : discountType}):</span>
                    <span className="tabular-nums font-semibold">-{formatVal(discountAmount)}</span>
                  </div>
                )}

                <div className="flex justify-between text-xs text-[#52606D]">
                  <span>GST ({taxRate}%):</span>
                  <span className="tabular-nums font-semibold text-[#18201D]">{formatVal(finalTax)}</span>
                </div>

                <div className="flex justify-between text-xs text-[#52606D]">
                  <span>Service Charge ({serviceChargeRate}%):</span>
                  <span className="tabular-nums font-semibold text-[#18201D]">{formatVal(finalServiceCharge)}</span>
                </div>

                {roundOffAmount !== 0 && (
                  <div className="flex justify-between text-[#64748B] text-[11px]">
                    <span>Round Off adjustment:</span>
                    <span className="tabular-nums">{roundOffAmount > 0 ? '+' : ''}{formatVal(roundOffAmount)}</span>
                  </div>
                )}

                <div className="flex justify-between items-center text-sm text-[#18201D] font-bold border-t border-[#E5E0D9] pt-2.5 mt-1 gap-2">
                  <span className="whitespace-nowrap">Grand Total (Payable):</span>
                  <span className="text-[#059669] font-extrabold text-lg tabular-nums whitespace-nowrap">{formatVal(roundedTotal)}</span>
                </div>
              </div>

              <div className="space-y-2.5">
                <span className="text-[11px] text-[#52606D] font-bold uppercase tracking-wider block">Select Settlement Mode</span>
                <div className="grid grid-cols-3 sm:grid-cols-5 gap-1.5">
                  {(['cash', 'upi', 'card', 'wallet', 'mixed'] as const).map((mode) => (
                    <Button 
                      key={mode}
                      variant={paymentMode === mode ? 'primary' : 'outline'}
                      size="sm"
                      onClick={() => setPaymentMode(mode)}
                      className="text-[11px] py-2 px-2 border-[#E5E0D9] uppercase tracking-wider font-bold whitespace-nowrap"
                    >
                      {mode}
                    </Button>
                  ))}
                </div>

                {paymentMode === 'mixed' && (
                  <Card className="p-3.5 border-[#E5E0D9] bg-[#FAF8F4] space-y-3">
                    <span className="text-[10px] text-[#52606D] uppercase font-bold tracking-wider">Breakdown Payments</span>
                    <div className="grid grid-cols-2 gap-2.5">
                      <Input 
                        label="Cash Settlement" 
                        type="number" 
                        placeholder="0.00" 
                        value={cashAmount} 
                        onChange={(e) => setCashAmount(e.target.value)} 
                        className="py-1.5 text-xs" 
                      />
                      <Input 
                        label="UPI Settlement" 
                        type="number" 
                        placeholder="0.00" 
                        value={upiAmount} 
                        onChange={(e) => setUpiAmount(e.target.value)} 
                        className="py-1.5 text-xs" 
                      />
                      <Input 
                        label="Card Settlement" 
                        type="number" 
                        placeholder="0.00" 
                        value={cardAmount} 
                        onChange={(e) => setCardAmount(e.target.value)} 
                        className="py-1.5 text-xs" 
                      />
                      <Input 
                        label="Wallets Settlement" 
                        type="number" 
                        placeholder="0.00" 
                        value={walletAmount} 
                        onChange={(e) => setWalletAmount(e.target.value)} 
                        className="py-1.5 text-xs" 
                      />
                    </div>

                    <div className="flex justify-between items-center text-[11px] pt-1.5 border-t border-[#E5E0D9]">
                      <span className="text-[#52606D] font-bold">Sum entered: {formatVal(totalPaidInMixed)}</span>
                      <span className={Math.abs(totalPaidInMixed - roundedTotal) <= 2 ? 'text-[#059669] font-bold' : 'text-red-600 font-bold'}>
                        Remaining: {formatVal(roundedTotal - totalPaidInMixed)}
                      </span>
                    </div>
                  </Card>
                )}
              </div>

              {!activeShift && (
                <div className="px-3 py-2 rounded-xl bg-amber-50 border border-amber-200 text-amber-800 text-[11px] font-medium">
                  Open a cash shift drawer from Shift Controls to enable invoice settlement.
                </div>
              )}

              <div className="grid grid-cols-2 gap-2.5 pt-1">
                <Button 
                  variant="outline" 
                  onClick={() => setIsHoldBillOpen(true)}
                  className="py-2.5 border-amber-300 bg-amber-50 hover:bg-amber-100 text-amber-800 font-bold whitespace-nowrap text-xs"
                >
                  Hold Bill Check
                </Button>
                <Button 
                  variant="primary" 
                  onClick={handleCompletePayment}
                  className="py-2.5 font-bold whitespace-nowrap text-xs bg-[#C9533B] hover:bg-[#A94332] text-white"
                  disabled={(paymentMode === 'mixed' && Math.abs(totalPaidInMixed - roundedTotal) > 2) || !activeShift}
                  title={!activeShift ? 'Open shift drawer to collect payments' : ''}
                >
                  Settle Invoice
                </Button>
              </div>

            </div>
          </div>
        )}
      </Modal>

      {/* MODAL 3: INVOICE PREVIEW SCREEN */}
      <Modal
        isOpen={isInvoicePreviewOpen}
        onClose={() => setIsInvoicePreviewOpen(false)}
        title="Settlement Invoice Sheet"
        size="xl"
      >
        {selectedOrder && (() => {
          const restaurantDisplayName =
            tenantSettings?.restaurantName ||
            tenantSettings?.name ||
            (selectedOrder as any)?.restaurantName ||
            'SpiralDine Restaurant';
          const restaurantAddrText =
            formatAddress(tenantSettings?.address) ||
            [tenantSettings?.address?.street, tenantSettings?.address?.city].filter(Boolean).join(', ') ||
            tenantSettings?.location ||
            'Main Dining Outlet';
          const gstText = tenantSettings?.gstNumber || tenantSettings?.gstin || '07AAAAA1111A1Z1';
          const fssaiText = tenantSettings?.fssaiNumber || tenantSettings?.fssai || '12345678901234';
          const rawTotalField = Number(selectedOrder.total || 0);
          const resolvedItems = (selectedOrder.items || []).map((item: any) => {
            const qty = Number(item.count ?? item.quantity ?? 1) || 1;
            const hasCentsField = item.pricePerUnit !== undefined && item.pricePerUnit !== null;
            const rawUnit = Number(hasCentsField ? item.pricePerUnit : (item.price ?? 0)) || 0;
            const looksLikeRupees =
              !hasCentsField && rawUnit > 0 && rawUnit < 1000 && (rawTotalField === 0 || rawTotalField < 15000);
            const unitCents = looksLikeRupees ? Math.round(rawUnit * 100) : rawUnit;
            const lineCents = item.isComplimentary ? 0 : unitCents * qty;
            return {
              ...item,
              _qty: qty,
              _unitCents: unitCents,
              _lineCents: lineCents,
            };
          });
          const fallbackItemsSubtotal = resolvedItems.reduce((acc, it) => acc + it._lineCents, 0);
          const displaySubtotal = Number(selectedOrder.subtotal || 0) > 0 ? Number(selectedOrder.subtotal) : fallbackItemsSubtotal;
          const displayTax = Number(selectedOrder.tax || 0);
          const displayService = Number(selectedOrder.serviceCharge || 0);
          const displayDiscount = Number(selectedOrder.discount || 0);
          const displayRoundOff = Number(selectedOrder.roundOff || 0);
          const displayTotal =
            rawTotalField > 0
              ? rawTotalField
              : Math.max(0, displaySubtotal - displayDiscount + displayTax + displayService + displayRoundOff);

          return (
          <div className="space-y-4 text-left text-xs text-[#18201D]">
            <div
              id="invoice-sheet"
              className="bg-[#FAF8F4] border border-[#E5E0D9] rounded-2xl p-4 sm:p-6 space-y-4 font-mono select-text relative overflow-hidden"
            >
              {selectedOrder.reprintCount ? (
                <div className="bg-amber-100/90 text-amber-900 border border-amber-300 rounded-xl py-1.5 px-3 text-center font-bold tracking-widest text-[11px] uppercase select-none">
                  Reprint Copy #{selectedOrder.reprintCount}
                </div>
              ) : null}

              <div className="text-center space-y-1.5 pb-4 border-b border-dashed border-[#D8DDD6]">
                <div className="w-10 h-10 bg-[#C9533B]/10 border border-[#C9533B]/20 rounded-xl flex items-center justify-center mx-auto mb-1">
                  <span className="text-[#C9533B] font-display font-extrabold text-base">
                    {restaurantDisplayName.trim().charAt(0).toUpperCase() || 'R'}
                  </span>
                </div>
                <h3 className="font-display font-extrabold text-sm sm:text-base text-[#18201D] uppercase tracking-wider">
                  {restaurantDisplayName}
                </h3>
                <p className="text-[11px] text-[#52606D] leading-relaxed break-words px-2">
                  {restaurantAddrText}
                </p>
                <p className="text-[10px] text-[#52606D] font-bold break-words">
                  GSTIN: {gstText} · FSSAI: {fssaiText}
                </p>
              </div>

              <div className="grid grid-cols-1 sm:grid-cols-2 gap-2.5 text-[11px] text-[#52606D] border-b border-dashed border-[#D8DDD6] pb-3.5">
                <div className="space-y-1 min-w-0">
                  <p className="truncate">
                    INVOICE NO:{' '}
                    <span className="font-bold text-[#18201D]">
                      {selectedOrder.invoiceNumber || `INV-${String(selectedOrder.orderId || '').slice(-6).toUpperCase() || 'TEMP'}`}
                    </span>
                  </p>
                  <p>
                    TABLE NO:{' '}
                    <span className="font-bold text-[#C9533B]">T-{selectedOrder.tableNumber || 'Walk-In'}</span>
                  </p>
                  <p className="truncate">
                    WAITER: <span className="text-[#18201D] font-semibold">{selectedOrder.waiterName || 'Server'}</span>
                  </p>
                </div>
                <div className="space-y-1 sm:text-right min-w-0">
                  <p>
                    DATE:{' '}
                    <span className="text-[#18201D] font-semibold">
                      {new Date(selectedOrder.paidAt || selectedOrder.createdAt || Date.now()).toLocaleDateString()}
                    </span>
                  </p>
                  <p>
                    TIME:{' '}
                    <span className="text-[#18201D] font-semibold">
                      {new Date(selectedOrder.paidAt || selectedOrder.createdAt || Date.now()).toLocaleTimeString()}
                    </span>
                  </p>
                  <p className="truncate">
                    CLIENT: <span className="text-[#18201D] font-semibold">{selectedOrder.customerName || 'Guest'}</span>
                  </p>
                </div>
              </div>

              <div className="space-y-2 border-b border-dashed border-[#D8DDD6] pb-3.5">
                <div className="flex items-center justify-between text-[10px] text-[#64748B] font-bold uppercase tracking-wider">
                  <span className="flex-1 min-w-0 pr-2">Item Description</span>
                  <span className="w-12 text-center shrink-0">Qty</span>
                  <span className="w-24 text-right shrink-0">Price</span>
                </div>

                {resolvedItems.map((item, idx) => (
                  <div key={idx} className="flex items-start justify-between text-[11px] gap-2">
                    <span className="flex-1 min-w-0 text-[#18201D] font-semibold break-words leading-snug">
                      {item.name}
                      {item.isComplimentary && (
                        <span className="ml-1.5 text-[9px] text-amber-700 bg-amber-100 px-1.5 py-0.5 rounded font-bold">
                          COMPLIMENTARY
                        </span>
                      )}
                    </span>
                    <span className="w-12 text-center text-[#52606D] shrink-0 tabular-nums">x{item._qty}</span>
                    <span
                      className={`w-24 text-right shrink-0 tabular-nums font-bold ${
                        item.isComplimentary ? 'text-[#059669]' : 'text-[#18201D]'
                      }`}
                    >
                      {formatVal(item._lineCents)}
                    </span>
                  </div>
                ))}
              </div>

              <div className="space-y-1.5 border-b border-dashed border-[#D8DDD6] pb-3.5 text-[11px] text-[#52606D]">
                <div className="flex justify-between gap-2">
                  <span>Subtotal:</span>
                  <span className="font-semibold text-[#18201D] tabular-nums">{formatVal(displaySubtotal)}</span>
                </div>
                {displayDiscount > 0 ? (
                  <div className="space-y-1.5">
                    <div className="flex justify-between gap-2 text-[#059669] font-semibold">
                      <span>Discount ({selectedOrder.discountLabel || 'Offer'}):</span>
                      <span className="tabular-nums">-{formatVal(displayDiscount)}</span>
                    </div>
                    {((selectedOrder as any).discountFunding === 'platform' ||
                      (selectedOrder.discountLabel && selectedOrder.discountLabel.toLowerCase().includes('special member'))) && (
                      <div className="p-2.5 bg-amber-50 border border-amber-200 rounded-xl text-[10px] space-y-1 text-left">
                        <div className="flex items-center justify-between text-amber-900 font-bold gap-2">
                          <span>Special Member (50% Platform Subsidized)</span>
                          <span className="bg-amber-200/70 text-amber-900 px-1.5 py-0.5 rounded text-[9px] shrink-0">
                            100% Reimbursed
                          </span>
                        </div>
                        <p className="text-amber-800 text-[10px] leading-snug">
                          This discount is covered 100% by SpiralDine. Restaurant receives full bill amount:{' '}
                          <strong className="text-[#18201D]">{formatVal(displaySubtotal + displayTax + displayService)}</strong>
                        </p>
                      </div>
                    )}
                  </div>
                ) : null}
                <div className="flex justify-between gap-2">
                  <span>Taxes (CGST+SGST):</span>
                  <span className="font-semibold text-[#18201D] tabular-nums">{formatVal(displayTax)}</span>
                </div>
                <div className="flex justify-between gap-2">
                  <span>Service Charge:</span>
                  <span className="font-semibold text-[#18201D] tabular-nums">{formatVal(displayService)}</span>
                </div>
                {displayRoundOff !== 0 ? (
                  <div className="flex justify-between gap-2 text-[10px] text-[#64748B]">
                    <span>Round Off:</span>
                    <span className="tabular-nums">
                      {displayRoundOff > 0 ? '+' : ''}
                      {formatVal(displayRoundOff)}
                    </span>
                  </div>
                ) : null}
                <div className="flex justify-between items-center font-extrabold text-[#18201D] text-xs sm:text-sm pt-2 border-t border-[#E5E0D9]">
                  <span>Grand Final Total:</span>
                  <span className="text-[#059669] text-sm sm:text-base tabular-nums">{formatVal(displayTotal)}</span>
                </div>
              </div>

              <div className="bg-white border border-[#E5E0D9] rounded-xl p-3 text-[11px] space-y-1">
                <p className="font-bold text-[#52606D] uppercase tracking-wider text-[10px]">Settlement Info</p>
                {(() => {
                  const m: Partial<IPaymentBreakdown> = selectedOrder.paymentMethods || {};
                  const parts = [];
                  if (m.cash) parts.push(`Cash: ${formatVal(m.cash)}`);
                  if (m.upi) parts.push(`UPI: ${formatVal(m.upi)}`);
                  if (m.card) parts.push(`Card: ${formatVal(m.card)}`);
                  if (m.wallet) parts.push(`Wallet: ${formatVal(m.wallet)}`);
                  const fallbackMode =
                    parts.join(' + ') ||
                    (selectedOrder.paymentMethod ? `${selectedOrder.paymentMethod}` : '') ||
                    (selectedOrder.paymentStatus === 'paid' ? 'Paid' : 'Pending Settlement');
                  return <p className="text-[#18201D] font-bold">{fallbackMode}</p>;
                })()}
              </div>

              <div className="flex flex-col items-center justify-center p-4 border border-[#E5E0D9] rounded-xl bg-white text-center gap-2">
                {invoiceQrDataUrl ? (
                  <img
                    src={invoiceQrDataUrl}
                    alt={`Verify receipt ${selectedOrder.invoiceNumber || selectedOrder.orderId}`}
                    className="w-28 h-28 rounded-lg border border-[#E5E0D9] bg-white p-1"
                  />
                ) : (
                  <div className="w-28 h-28 rounded-lg border border-dashed border-[#D8DDD6] flex items-center justify-center text-[10px] text-[#64748B]">
                    Generating QR...
                  </div>
                )}
                <div className="space-y-1">
                  <span className="text-[10px] font-bold uppercase tracking-wider text-[#18201D] block">
                    Scan to Verify Settled Check
                  </span>
                  <a
                    href={`/verify-invoice?tenant=${encodeURIComponent(
                      user?.tenantId || (selectedOrder as any)?.tenantId || ''
                    )}&order=${encodeURIComponent(selectedOrder.orderId)}&inv=${encodeURIComponent(
                      selectedOrder.invoiceNumber || ''
                    )}`}
                    target="_blank"
                    rel="noopener noreferrer"
                    className="text-[10px] text-[#C9533B] hover:underline font-semibold inline-block"
                  >
                    Open Verification Link
                  </a>
                  <span className="text-[10px] text-[#52606D] font-medium block">Thank you! Visit again.</span>
                </div>
              </div>

              {selectedOrder.reprintsLog && selectedOrder.reprintsLog.length > 0 && (
                <div className="text-[10px] text-[#52606D] border-t border-dashed border-[#D8DDD6] pt-2.5 space-y-0.5">
                  <p className="font-bold text-[#18201D]">Reprint Audit Timeline Logs:</p>
                  {selectedOrder.reprintsLog.map((l, i) => (
                    <p key={i}>
                      Copy #{i + 1} at {new Date(l.timestamp).toLocaleTimeString()} by {l.reprintedByName} ({l.reason})
                    </p>
                  ))}
                </div>
              )}

              <p className="text-[10px] text-[#64748B] text-center font-medium pt-1">
                Powered by Spiral Dine SaaS Suite. All transactions logged in auditing servers.
              </p>
            </div>

            <div className="grid grid-cols-2 sm:grid-cols-5 gap-2 pt-1">
              <Button
                variant="primary"
                size="sm"
                onClick={() => {
                  if (!isAuthorizedOwner) {
                    toast.error('Only Owners may trigger reprints.');
                    return;
                  }
                  setIsReprintModalOpen(true);
                }}
                className="text-xs py-2 bg-amber-500 hover:bg-amber-600 text-white font-bold whitespace-nowrap"
              >
                <Printer className="w-3.5 h-3.5 mr-1" /> Reprint
              </Button>
              <Button
                variant="outline"
                size="sm"
                onClick={() => handleInvoiceAction('Print')}
                className="text-xs py-2 border-[#E5E0D9] bg-white text-[#18201D] hover:bg-[#FAF8F4] font-semibold whitespace-nowrap"
              >
                Print
              </Button>
              <Button
                variant="outline"
                size="sm"
                onClick={() => handleInvoiceAction('PDF')}
                className="text-xs py-2 border-[#E5E0D9] bg-white text-[#18201D] hover:bg-[#FAF8F4] font-semibold whitespace-nowrap"
              >
                PDF
              </Button>
              <Button
                variant="outline"
                size="sm"
                onClick={() => handleInvoiceAction('Email')}
                className="text-xs py-2 border-[#E5E0D9] bg-white text-[#18201D] hover:bg-[#FAF8F4] font-semibold whitespace-nowrap"
              >
                Email
              </Button>
              <Button
                variant="outline"
                size="sm"
                onClick={() => handleInvoiceAction('WhatsApp')}
                className="text-xs py-2 border-[#E5E0D9] bg-white text-[#18201D] hover:bg-[#FAF8F4] font-semibold whitespace-nowrap col-span-2 sm:col-span-1"
              >
                WhatsApp
              </Button>
            </div>

            <Button
              variant="primary"
              onClick={() => setIsInvoicePreviewOpen(false)}
              className="w-full py-2.5 font-bold bg-[#C9533B] hover:bg-[#A94332] text-white"
            >
              Close Invoice
            </Button>
          </div>
          );
        })()}
      </Modal>

      {/* MODAL 4: SUPERVISOR/OWNER OVERRIDE PIN */}
      <Modal
        isOpen={isPinModalOpen}
        onClose={() => {
          setIsPinModalOpen(false);
          setManagerPin('');
        }}
        title="Supervisor Override Authorization"
      >
        <div className="space-y-4 text-left">
          <div className="p-3.5 bg-amber-500/5 border border-amber-500/10 rounded-xl flex gap-2.5 text-amber-300 text-xs">
            <Lock className="w-4 h-4 text-amber-400 shrink-0 mt-0.5" />
            <p className="font-semibold">Security Gate: Discount value requested requires supervisor confirmation credentials.</p>
          </div>

          <Input 
            label="Manager Approval PIN *" 
            type="password" 
            value={managerPin}
            onChange={(e) => setManagerPin(e.target.value)}
            className="py-2"
          />

          <div className="flex gap-3 pt-2">
            <Button 
              variant="secondary" 
              onClick={() => {
                setIsPinModalOpen(false);
                setManagerPin('');
              }}
              className="flex-1"
            >
              Cancel
            </Button>
            <Button 
              variant="primary" 
              onClick={handleVerifyManagerPin}
              className="flex-1 font-bold"
            >
              Approve
            </Button>
          </div>
        </div>
      </Modal>

      {/* MODAL 5: REFUND PROCESSING MODAL */}
      <Modal
        isOpen={isRefundModalOpen}
        onClose={() => setIsRefundModalOpen(false)}
        title={`Process Refund — Invoice #${refundTargetOrder?.invoiceNumber}`}
      >
        {refundTargetOrder && (
          <div className="space-y-4 text-left text-xs">
            <div className="p-3 bg-slate-950/40 border border-slate-850 rounded-xl space-y-1 font-medium">
              <div className="flex justify-between">
                <span>Invoice Total:</span>
                <span className="text-emerald-450 font-bold">{formatVal(refundTargetOrder.total || 0)}</span>
              </div>
              <div className="flex justify-between">
                <span>Payment Mode:</span>
                <span>Original Settled Channels</span>
              </div>
            </div>

            <div className="space-y-2">
              <span className="text-[10px] text-slate-500 font-bold uppercase tracking-wider block">Refund Action Type</span>
              <div className="grid grid-cols-3 gap-2">
                <Button 
                  variant={refundType === 'full' ? 'primary' : 'outline'}
                  size="sm"
                  onClick={() => setRefundType('full')}
                  className="text-[10px] border-slate-850 font-semibold"
                >
                  Full Refund
                </Button>
                <Button 
                  variant={refundType === 'partial' ? 'primary' : 'outline'}
                  size="sm"
                  onClick={() => setRefundType('partial')}
                  className="text-[10px] border-slate-850 font-semibold"
                >
                  Partial Refund
                </Button>
                <Button 
                  variant={refundType === 'void' ? 'primary' : 'outline'}
                  size="sm"
                  onClick={() => setRefundType('void')}
                  className="text-[10px] border-slate-850 font-semibold"
                >
                  Void Bill
                </Button>
              </div>
            </div>

            {refundType === 'partial' && (
              <Input 
                label={`Partial Refund Amount (${currencySymbol}) *`}
                type="number"
                placeholder="0.00"
                value={refundAmountInput}
                onChange={(e) => setRefundAmountInput(e.target.value)}
                className="py-2"
              />
            )}

            <Input 
              label="Auditable Return Reason *" 
              type="text"
              value={refundReason}
              onChange={(e) => setRefundReason(e.target.value)}
              className="py-2"
            />

            <div className="flex gap-3 pt-2">
              <Button 
                variant="secondary" 
                onClick={() => setIsRefundModalOpen(false)}
                className="flex-1"
                disabled={isRefunding}
              >
                Cancel
              </Button>
              <Button 
                variant="primary" 
                onClick={handleProcessRefund}
                className="flex-1 bg-red-500 hover:bg-red-650 text-white font-bold"
                isLoading={isRefunding}
              >
                Issue Refund
              </Button>
            </div>
          </div>
        )}
      </Modal>

      {/* v1.1 OPEN CASH DRAWER MODAL */}
      <Modal
        isOpen={isOpeningShiftOpen}
        onClose={() => setIsOpeningShiftOpen(false)}
        title="Open Cash Drawer (Start Shift)"
      >
        <div className="space-y-4 text-left">
          <p className="text-xs text-slate-400">Initialize the register starting base float amount to open transactions settles desk.</p>
          <Input
            label={`Opening Base Cash (${currencySymbol}) *`}
            type="number"
            placeholder="0.00"
            value={openingCashInput}
            onChange={(e) => setOpeningCashInput(e.target.value)}
            className="py-2 text-sm"
          />

          <div className="flex gap-3 pt-2">
            <Button 
              variant="secondary" 
              className="flex-1" 
              onClick={() => setIsOpeningShiftOpen(false)}
            >
              Cancel
            </Button>
            <Button 
              variant="primary" 
              className="flex-1 font-bold bg-emerald-500 hover:bg-emerald-600 text-slate-950" 
              onClick={handleOpenShift}
              disabled={!openingCashInput.trim()}
            >
              Open Shift Drawer
            </Button>
          </div>
        </div>
      </Modal>

      {/* v1.1 CLOSE SHIFT DRAWER MODAL */}
      <Modal
        isOpen={isClosingShiftOpen}
        onClose={() => setIsClosingShiftOpen(false)}
        title="Close Cash Drawer (Shift Summary Report)"
        size="md"
      >
        {activeShift && (
          <div className="space-y-4 text-left text-xs font-mono max-h-[85vh] overflow-y-auto pr-1">
            <div className="border-b border-slate-800 pb-2 text-center">
              <h3 className="font-bold text-textPearl text-sm">SHIFT BALANCES SUMMARY</h3>
              <p className="text-[10px] text-slate-500 mt-1">Operator: {activeShift.operator}</p>
              <p className="text-[10px] text-slate-500">Opened at: {formatTimestamp(activeShift.openingTime)}</p>
            </div>

            <div className="space-y-1.5 border-b border-slate-850 pb-3">
              <div className="flex justify-between font-bold text-textPearl mb-1">
                <span>REVENUE STREAMS</span>
                <span>ACCUMULATION</span>
              </div>
              <div className="flex justify-between">
                <span>Opening Cash Float:</span>
                <span>{formatVal(activeShift.openingCash)}</span>
              </div>
              <div className="flex justify-between text-slate-350">
                <span>Cash Sales:</span>
                <span>+{formatVal(shiftCalculations.cashSales)}</span>
              </div>
              <div className="flex justify-between">
                <span>UPI Sales:</span>
                <span>{formatVal(shiftCalculations.upiSales)}</span>
              </div>
              <div className="flex justify-between">
                <span>Card Sales:</span>
                <span>{formatVal(shiftCalculations.cardSales)}</span>
              </div>
              <div className="flex justify-between">
                <span>Wallet Sales:</span>
                <span>{formatVal(shiftCalculations.walletSales)}</span>
              </div>
              <div className="flex justify-between text-red-400">
                <span>Total Refunds:</span>
                <span>-{formatVal(shiftCalculations.totalRefunds)}</span>
              </div>
              <div className="flex justify-between text-red-400">
                <span>Discounts Applied:</span>
                <span>-{formatVal(shiftCalculations.totalDiscounts)}</span>
              </div>
              <div className="flex justify-between text-amber-400">
                <span>Complimentary Value:</span>
                <span>{formatVal(shiftCalculations.totalComplimentaryValue)}</span>
              </div>
            </div>

            <div className="p-3.5 bg-[#FAF8F4] border border-[#E5E0D9] rounded-xl space-y-1.5">
              <div className="flex justify-between font-bold text-[#18201D]">
                <span>Expected Closing Cash Float:</span>
                <span className="text-[#059669]">{formatVal(shiftCalculations.expectedClosingCash)}</span>
              </div>
              <p className="text-[10px] text-[#52606D] font-semibold">(Formula: Opening Cash Float + Cash Sales - Cash Refunds)</p>
            </div>

            <Input
              label={`Counted Closing Cash Drawer (${currencySymbol}) *`}
              type="number"
              placeholder="0.00"
              value={actualClosingCashInput}
              onChange={(e) => setActualClosingCashInput(e.target.value)}
              className="py-2 text-sm"
            />

            <div className="flex gap-3 pt-2">
              <Button 
                variant="secondary" 
                className="flex-1" 
                onClick={() => setIsClosingShiftOpen(false)}
              >
                Cancel
              </Button>
              <Button 
                variant="primary" 
                className="flex-1 font-bold bg-red-500 hover:bg-red-655 text-white" 
                onClick={handleCloseShift}
                disabled={!actualClosingCashInput.trim()}
              >
                Generate & Close
              </Button>
            </div>
          </div>
        )}
      </Modal>

      {/* v1.1 COMPLIMENTARY REASON MODAL */}
      <Modal
        isOpen={isComplimentaryModalOpen}
        onClose={() => {
          setIsComplimentaryModalOpen(false);
          setComplimentaryReason('');
        }}
        title={`Audit: Gift Complimentary — ${complimentaryItemTarget?.name}`}
      >
        {complimentaryItemTarget && (
          <div className="space-y-4 text-left">
            <p className="text-xs text-slate-400">Marking items as complimentary will set their pricing effect to ₹0 on this bill check. This action will be audited.</p>
            <Input 
              label="Complimentary Reason / Occasion *" 
              type="text"
              value={complimentaryReason}
              onChange={(e) => setComplimentaryReason(e.target.value)}
              className="py-2"
            />

            <div className="flex gap-3 pt-2">
              <Button 
                variant="secondary" 
                className="flex-1" 
                onClick={() => {
                  setIsComplimentaryModalOpen(false);
                  setComplimentaryReason('');
                }}
              >
                Cancel
              </Button>
              <Button 
                variant="primary" 
                className="flex-1 font-bold bg-amber-500 hover:bg-amber-600 text-slate-950" 
                onClick={handleMarkItemComplimentary}
                disabled={!complimentaryReason.trim()}
              >
                Confirm Complimentary
              </Button>
            </div>
          </div>
        )}
      </Modal>

      {/* EMAIL INVOICE MODAL */}
      <Modal
        isOpen={isEmailInvoiceOpen}
        onClose={() => {
          if (!isSendingInvoiceEmail) setIsEmailInvoiceOpen(false);
        }}
        title="Send Invoice via Email"
        size="md"
      >
        <form onSubmit={handleSendInvoiceEmailSubmit} className="space-y-4 text-left">
          <p className="text-xs text-[#52606D]">
            Send the itemized settlement receipt for{' '}
            <strong className="text-[#18201D]">
              {selectedOrder?.invoiceNumber || `#${selectedOrder?.orderId?.slice(-6).toUpperCase() || ''}`}
            </strong>{' '}
            to the guest from <strong className="text-[#12352D]">support@spiralworld.in</strong>.
          </p>
          <Input
            label="Recipient Email Address *"
            type="email"
            placeholder="guest@example.com"
            value={invoiceEmailTarget}
            onChange={(e) => setInvoiceEmailTarget(e.target.value)}
            disabled={isSendingInvoiceEmail}
            required
          />

          <div className="flex gap-3 pt-2">
            <Button
              type="button"
              variant="secondary"
              className="flex-1"
              onClick={() => setIsEmailInvoiceOpen(false)}
              disabled={isSendingInvoiceEmail}
            >
              Cancel
            </Button>
            <Button
              type="submit"
              variant="primary"
              className="flex-1 font-bold bg-[#C9533B] hover:bg-[#A94332] text-white"
              isLoading={isSendingInvoiceEmail}
            >
              Send Email
            </Button>
          </div>
        </form>
      </Modal>

      {/* v1.1 REPRINT INVOICE MODAL REASON CAPTURE */}
      <Modal
        isOpen={isReprintModalOpen}
        onClose={() => {
          setIsReprintModalOpen(false);
          setReprintReason('');
        }}
        title="Reprint Invoice Authorization"
      >
        <div className="space-y-4 text-left">
          <p className="text-xs text-[#52606D]">Specify reason to reprint invoice for audit logging tracking files.</p>
          <Input 
            label="Reprint Reason (Optional)" 
            type="text"
            placeholder="e.g. Guest copy, smudged thermal print"
            value={reprintReason}
            onChange={(e) => setReprintReason(e.target.value)}
            className="py-2"
          />

          <div className="flex gap-3 pt-2">
            <Button 
              variant="secondary" 
              className="flex-1" 
              onClick={() => {
                setIsReprintModalOpen(false);
                setReprintReason('');
              }}
            >
              Cancel
            </Button>
            <Button 
              variant="primary" 
              className="flex-1 font-bold bg-amber-500 hover:bg-amber-600 text-white" 
              onClick={handleReprintInvoice}
            >
              Print Invoice Copy
            </Button>
          </div>
        </div>
      </Modal>

      {/* v1.1 BILL HOLD REASON MODAL */}
      <Modal
        isOpen={isHoldBillOpen}
        onClose={() => setIsHoldBillOpen(false)}
        title={`Hold Bill check — Table ${selectedOrder?.tableNumber}`}
      >
        <div className="space-y-4 text-left">
          <span className="text-[10px] text-slate-500 font-bold uppercase tracking-wider block">Hold Reason Category</span>
          <Select
            options={[
              { value: 'Customer Ordering More', label: 'Customer Ordering More' },
              { value: 'Temporary Pause', label: 'Temporary Pause' },
              { value: 'Table Change', label: 'Table Change' },
              { value: 'Custom', label: 'Custom Reason...' }
            ]}
            value={holdReason}
            onChange={(e) => setHoldReason(e.target.value)}
            className="py-1.5 text-xs"
          />

          {holdReason === 'Custom' && (
            <Input 
              label="Custom Hold Reason *" 
              placeholder="Describe pause reason..." 
              value={customHoldReason}
              onChange={(e) => setCustomHoldReason(e.target.value)}
              className="py-2"
            />
          )}

          <div className="flex gap-3 pt-2">
            <Button 
              variant="secondary" 
              className="flex-1" 
              onClick={() => setIsHoldBillOpen(false)}
            >
              Cancel
            </Button>
            <Button 
              variant="primary" 
              className="flex-1 font-bold" 
              onClick={handleHoldBill}
            >
              Hold Bill Check
            </Button>
          </div>
        </div>
      </Modal>

      {/* Canonical Authoritative Bill Modal for Owner / Reception Desk */}
      {canonicalBillOrder && user?.tenantId && (
        <CanonicalBillModal
          isOpen={isCanonicalBillOpen}
          onClose={() => {
            setIsCanonicalBillOpen(false);
            setCanonicalBillOrder(null);
          }}
          tenantId={user.tenantId}
          orderId={canonicalBillOrder.orderId}
          mode="owner"
          restaurantName={(canonicalBillOrder as any).restaurantName || tenantSettings?.name || 'Restaurant'}
          onPaymentSettled={() => {
            setIsCanonicalBillOpen(false);
            setCanonicalBillOrder(null);
            toast.success('Bill settled successfully!', { icon: '💰' });
          }}
        />
      )}

    </div>
  );
};

export default OwnerBilling;
