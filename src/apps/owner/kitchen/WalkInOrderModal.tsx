import React, { useState } from 'react';
import { db } from '../../../config/firebase';
import { doc, setDoc } from 'firebase/firestore';
import { useAuth } from '../../../context/AuthContext';
import { inferCourseForItem, inferStationForItem } from '../../../shared/services/kitchenService';
import { orderService } from '../../../shared/services/orderService';
import { formatPrice } from '../../../utils/format';
import HorizontalMenuItemCard from '../../../shared/ui/menu/HorizontalMenuItemCard';
import { X, Utensils, Check, Search } from 'lucide-react';
import toast from 'react-hot-toast';

interface IWalkInOrderModalProps {
  isOpen: boolean;
  onClose: () => void;
  menuItems: any[];
}

export const WalkInOrderModal: React.FC<IWalkInOrderModalProps> = ({
  isOpen,
  onClose,
  menuItems,
}) => {
  const { user } = useAuth();
  const [tableNumber, setTableNumber] = useState('1');
  const [customerName, setCustomerName] = useState('Walk-in Guest');
  const [customerType, setCustomerType] = useState<'dine-in' | 'takeaway'>('dine-in');
  const [selectedItems, setSelectedItems] = useState<Record<string, number>>({});
  const [searchQuery, setSearchQuery] = useState('');
  const [selectedCategory, setSelectedCategory] = useState('All');
  const [notes, setNotes] = useState('');
  const [isSubmitting, setIsSubmitting] = useState(false);

  if (!isOpen) return null;

  const categories = ['All', ...Array.from(new Set(menuItems.map(m => m.category).filter(Boolean)))];
  const filteredMenuItems = menuItems.filter(item => {
    if (selectedCategory !== 'All' && item.category !== selectedCategory) return false;
    if (searchQuery.trim()) {
      const q = searchQuery.toLowerCase().trim();
      const matchName = String(item.name || '').toLowerCase().includes(q);
      const matchDesc = String(item.description || '').toLowerCase().includes(q);
      const matchCat = String(item.category || '').toLowerCase().includes(q);
      if (!matchName && !matchDesc && !matchCat) return false;
    }
    return true;
  });

  const handleSetQty = (itemId: string, nextQty: number) => {
    const clean = Math.max(0, Math.floor(nextQty));
    setSelectedItems(prev => {
      const copy = { ...prev };
      if (clean === 0) {
        delete copy[itemId];
      } else {
        copy[itemId] = clean;
      }
      return copy;
    });
  };

  const handleCreateOrder = async (e: React.FormEvent) => {
    e.preventDefault();
    if (!user?.tenantId) {
      toast.error('Restaurant context missing.');
      return;
    }

    const itemEntries = Object.entries(selectedItems);
    if (itemEntries.length === 0) {
      toast.error('Please select at least one menu item.');
      return;
    }

    setIsSubmitting(true);
    try {
      const nowIso = new Date().toISOString();
      const generatedOrderId = `ORD-${Date.now().toString().slice(-8)}`;

      const orderItems = itemEntries.map(([itemId, count], idx) => {
        const menuItem = menuItems.find(m => m.id === itemId);
        const name = menuItem?.name || 'Dish';
        const price = Number(menuItem?.price || 0);
        const course = inferCourseForItem(name, menuItem?.category);
        const station = inferStationForItem(name, menuItem?.category);
        const itemUniqueId = `${generatedOrderId}-item-${idx}`;

        return {
          id: itemUniqueId,
          orderItemId: itemUniqueId,
          itemId,
          name,
          count,
          price,
          status: 'NOT_STARTED',
          prepStatus: 'NOT_STARTED',
          course,
          station,
          prepTimeMinutes: menuItem?.prepTimeMinutes || 12,
          isVeg: menuItem?.isVeg ?? menuItem?.veg ?? true,
        };
      });

      const totalAmount = orderItems.reduce((acc, item) => acc + (item.price * item.count), 0);

      let resolvedTableId = `TBL-${tableNumber.trim() || 'Walk-in'}`;
      let resolvedTableName = `Table ${tableNumber.trim() || 'Walk-in'}`;

      if (customerType === 'dine-in' && tableNumber.trim()) {
        try {
          const { tableService } = await import('../../../shared/services/tableService');
          const tableMatch = await tableService.findTableByNumberOrId(user.tenantId, tableNumber.trim());
          if (tableMatch) {
            resolvedTableId = tableMatch.id;
            resolvedTableName = tableMatch.table.tableName || `Table ${tableMatch.table.number || tableNumber.trim()}`;
          }
        } catch (_) {}
      }

      const orderDoc = {
        id: generatedOrderId,
        orderId: generatedOrderId,
        tenantId: user.tenantId,
        branchId: 'main',
        tableNumber: tableNumber.trim() || 'Walk-in',
        tableId: resolvedTableId,
        tableName: resolvedTableName,
        customerName: customerName.trim() || 'Walk-in Guest',
        customerType,
        status: 'PLACED',
        paymentStatus: 'pending',
        priority: 'normal',
        items: orderItems,
        total: totalAmount,
        subtotal: totalAmount,
        totalAmount,
        notes: notes.trim(),
        orderSource: 'kds_walk_in',
        waiterName: user.displayName || 'Counter Staff',
        createdAt: nowIso,
        updatedAt: nowIso,
        timeline: [
          {
            type: 'PLACED',
            title: 'Order Placed (KDS Walk-in)',
            performedBy: user.displayName || 'Kitchen Chef',
            timestamp: nowIso,
          }
        ],
      };

      let createdOrderId = generatedOrderId;
      let apiSuccess = false;
      try {
        const createResult = await orderService.createValidatedOrder({
          tenantId: user.tenantId,
          orderSource: 'pos',
          orderType: customerType === 'dine-in' ? 'dine_in' : 'takeaway',
          customerId: 'walk-in',
          tableNumber: tableNumber.trim() || 'Walk-in',
          tableName: resolvedTableName,
          customerName: customerName.trim() || 'Walk-in Guest',
          specialInstructions: notes.trim(),
          items: itemEntries.map(([itemId, count]) => ({
            itemId,
            count: Number(count),
          })),
        });

        if (createResult && (createResult.orderId || (createResult as any).id)) {
          createdOrderId = createResult.orderId || (createResult as any).id;
          apiSuccess = true;
        }
      } catch (apiErr: any) {
        console.warn('[WalkInOrderModal] Serverless order creation fallback to local write:', apiErr);
      }

      if (!apiSuccess) {
        await setDoc(doc(db, 'restaurants', user.tenantId, 'orders', generatedOrderId), orderDoc);
      }

      // If dine-in, synchronize table occupancy and link active order
      if (customerType === 'dine-in' && tableNumber.trim()) {
        try {
          const { tableService } = await import('../../../shared/services/tableService');
          await tableService.setTableOccupiedWithOrder(
            user.tenantId,
            tableNumber.trim(),
            createdOrderId,
            {
              total: totalAmount,
              itemsCount: orderItems.length,
              customerName: customerName.trim() || 'Walk-in Guest',
            }
          );
        } catch (tableErr) {
          console.warn('[WalkInOrderModal] Table occupancy update notice:', tableErr);
        }
      }

      toast.success(`Order #${createdOrderId} placed successfully for Table ${tableNumber}!`);
      setSelectedItems({});
      setNotes('');
      onClose();
    } catch (err: any) {
      console.error('Failed to create walk-in order:', err);
      toast.error('Failed to create order. Please retry.');
    } finally {
      setIsSubmitting(false);
    }
  };

  return (
    <div className="fixed inset-0 z-50 flex items-center justify-center bg-black/50 backdrop-blur-xs p-4">
      <div className="bg-white border border-[#E3DED5] rounded-2xl w-full max-w-2xl shadow-xl overflow-hidden flex flex-col max-h-[90vh]">
        {/* Modal Header */}
        <div className="p-4 px-5 border-b border-[#E3DED5] flex items-center justify-between bg-[#FBF9F5]">
          <div className="flex items-center space-x-2.5">
            <div className="w-8 h-8 rounded-lg bg-[#183B2B] text-white flex items-center justify-center">
              <Utensils className="w-4 h-4" />
            </div>
            <div>
              <h2 className="font-bold text-base text-[#18201D] leading-tight">
                New Walk-In Order
              </h2>
              <p className="text-xs text-[#71717A]">
                Dispatch order directly to kitchen stations
              </p>
            </div>
          </div>
          <button
            onClick={onClose}
            className="w-8 h-8 rounded-lg text-stone-500 hover:text-stone-800 hover:bg-stone-100 flex items-center justify-center transition-colors"
          >
            <X className="w-4 h-4" />
          </button>
        </div>

        {/* Modal Body */}
        <form onSubmit={handleCreateOrder} className="p-5 overflow-y-auto space-y-4 flex-1 text-left">
          {/* Table & Type */}
          <div className="grid grid-cols-2 gap-3">
            <div>
              <label className="block text-xs font-bold text-[#18201D] mb-1">
                Table Number *
              </label>
              <input
                type="text"
                value={tableNumber}
                onChange={e => setTableNumber(e.target.value)}
                required
                className="w-full px-3 py-2 text-xs border border-[#E3DED5] rounded-xl outline-none focus:border-[#183B2B] bg-[#FAF8F5]"
              />
            </div>

            <div>
              <label className="block text-xs font-bold text-[#18201D] mb-1">
                Order Type
              </label>
              <select
                value={customerType}
                onChange={e => setCustomerType(e.target.value as any)}
                className="w-full px-3 py-2 text-xs border border-[#E3DED5] rounded-xl outline-none focus:border-[#183B2B] bg-[#FAF8F5]"
              >
                <option value="dine-in">Dine-In</option>
                <option value="takeaway">Takeaway</option>
              </select>
            </div>
          </div>

          {/* Customer Name */}
          <div>
            <label className="block text-xs font-bold text-[#18201D] mb-1">
              Customer Name
            </label>
            <input
              type="text"
              value={customerName}
              onChange={e => setCustomerName(e.target.value)}
              placeholder="Guest Name"
              className="w-full px-3 py-2 text-xs border border-[#E3DED5] rounded-xl outline-none focus:border-[#183B2B] bg-[#FAF8F5]"
            />
          </div>

          {/* Menu Items Selector */}
          <div className="space-y-2.5">
            <div className="flex items-center justify-between gap-2">
              <label className="block text-xs font-bold text-[#18201D]">
                Select Dishes ({Object.keys(selectedItems).length} selected)
              </label>
              <div className="relative w-44 sm:w-56">
                <Search className="w-3.5 h-3.5 text-[#71717A] absolute left-2.5 top-1/2 -translate-y-1/2" />
                <input
                  type="text"
                  value={searchQuery}
                  onChange={e => setSearchQuery(e.target.value)}
                  placeholder="Search menu..."
                  className="w-full pl-8 pr-2.5 py-1.5 text-xs border border-[#E3DED5] rounded-lg outline-none focus:border-[#183B2B] bg-[#FAF8F5]"
                />
              </div>
            </div>

            {categories.length > 1 && (
              <div className="flex items-center gap-1.5 overflow-x-auto pb-1">
                {categories.map(cat => (
                  <button
                    key={cat}
                    type="button"
                    onClick={() => setSelectedCategory(cat)}
                    className={`px-2.5 py-1 rounded-full text-[11px] font-bold whitespace-nowrap border transition-colors cursor-pointer ${
                      selectedCategory === cat
                        ? 'bg-[#183B2B] border-[#183B2B] text-white'
                        : 'bg-white border-[#E3DED5] text-[#5F6875] hover:text-[#18201D]'
                    }`}
                  >
                    {cat}
                  </button>
                ))}
              </div>
            )}

            <div className="max-h-72 overflow-y-auto space-y-2.5 pr-1">
              {filteredMenuItems.length === 0 ? (
                <div className="p-6 text-center text-xs text-stone-500 border border-[#E3DED5] rounded-xl bg-[#FAF8F5]">
                  No active menu items match your filter.
                </div>
              ) : (
                filteredMenuItems.map(item => {
                  const qty = selectedItems[item.id] || 0;
                  const isAvailable = item.isAvailable !== false && item.available !== false;
                  const effectivePrice = Number(item.discountPrice || item.price || 0);
                  return (
                    <HorizontalMenuItemCard
                      key={item.id}
                      id={item.id}
                      name={item.name}
                      description={item.description}
                      imageUrl={item.imageUrl || item.image}
                      isVeg={item.isVeg ?? item.veg ?? true}
                      isAvailable={isAvailable}
                      rating={item.rating ?? item.avgRating ?? null}
                      promoBadge={item.category || null}
                      prepTime={item.prepTimeMinutes || item.preparationTime || null}
                      formattedPrice={formatPrice(effectivePrice)}
                      formattedOriginalPrice={
                        item.discountPrice && item.discountPrice < item.price
                          ? formatPrice(item.price)
                          : null
                      }
                      quantity={qty}
                      onQuantityChange={(nextQty) => handleSetQty(item.id, nextQty)}
                      variant="kitchen"
                      addLabel="Add"
                    />
                  );
                })
              )}
            </div>
          </div>

          {/* Special Instructions */}
          <div>
            <label className="block text-xs font-bold text-[#18201D] mb-1">
              Kitchen Instructions / Notes
            </label>
            <textarea
              rows={2}
              value={notes}
              onChange={e => setNotes(e.target.value)}
              className="w-full px-3 py-2 text-xs border border-[#E3DED5] rounded-xl outline-none focus:border-[#183B2B] bg-[#FAF8F5]"
            />
          </div>

          {/* Footer Submit */}
          <div className="pt-2 flex items-center justify-end space-x-2">
            <button
              type="button"
              onClick={onClose}
              disabled={isSubmitting}
              className="px-4 py-2 text-xs font-semibold text-stone-600 hover:text-stone-900 border border-[#E3DED5] rounded-xl hover:bg-stone-50 transition-colors"
            >
              Cancel
            </button>
            <button
              type="submit"
              disabled={isSubmitting || Object.keys(selectedItems).length === 0}
              className="px-4 py-2 text-xs font-bold text-white bg-[#183B2B] hover:bg-[#132E22] disabled:opacity-50 rounded-xl transition-all flex items-center space-x-1.5 shadow-sm"
            >
              <Check className="w-3.5 h-3.5" />
              <span>{isSubmitting ? 'Creating Order...' : 'Dispatch to Kitchen'}</span>
            </button>
          </div>
        </form>
      </div>
    </div>
  );
};

export default WalkInOrderModal;

