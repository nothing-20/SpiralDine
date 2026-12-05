import { ordersService, kitchenTicketsService } from '../firebase/firestore';
import { IOrder } from '../domain/orders/types';
import { kotService } from './kotService';
import { orderValidationService, IOrderCreationRequest, IValidatedOrderResult } from './orderValidationService';

/**
 * Service for handling Order and Kitchen Ticket database operations.
 * Connects the frontend to Firestore collection streams.
 */
export const orderService = {
  /**
   * Creates an authoritatively validated order through the trusted validation boundary.
   * In browser environments, routes through /api/orders/create with Firebase ID token.
   */
  createValidatedOrder: async (
    request: IOrderCreationRequest,
    options?: { dbInstance?: any; actor?: any; skipKotCreation?: boolean }
  ): Promise<IValidatedOrderResult> => {
    if (typeof window !== 'undefined' && typeof fetch !== 'undefined') {
      const { auth } = await import('../firebase/config');
      const token = await auth.currentUser?.getIdToken();
      const headers: Record<string, string> = { 'Content-Type': 'application/json' };
      if (token) {
        headers['Authorization'] = `Bearer ${token}`;
      }
      let res: Response;
      try {
        res = await fetch('/api/orders/create', {
          method: 'POST',
          headers,
          body: JSON.stringify(request)
        });
      } catch (networkErr: any) {
        const err = new Error(
          networkErr?.message || 'Unable to reach the order server. Please check your connection and try again.'
        ) as Error & { status?: number };
        err.status = 503;
        throw err;
      }

      if (res.ok) {
        return await res.json();
      }

      const errData = await res.json().catch(() => ({}));
      const defaultMsg =
        res.status === 401
          ? 'Your session has expired. Please reload and try again.'
          : res.status === 403
            ? 'You are not authorized to place this order for the selected table.'
            : res.status === 404
              ? 'Order service endpoint or restaurant menu item was not found.'
              : res.status === 409
                ? 'Order conflict detected (duplicate submission or table/menu update). Please refresh and retry.'
                : `Order creation failed with status ${res.status}`;
      const apiErr = new Error(errData.error || defaultMsg) as Error & {
        status?: number;
        code?: string;
      };
      apiErr.status = res.status;
      if (errData.code) apiErr.code = errData.code;
      throw apiErr;
    }
    return orderValidationService.validateAndCreateOrder(request, options);
  },

  /**
   * Retrieves all orders for a tenant, or all orders if no tenant is specified.
   * 
   * @param tenantId - Optional tenant identifier to filter orders.
   * @returns A promise resolving to an array of orders.
   */
  getOrders: (tenantId?: string) => ordersService.getAll(tenantId) as Promise<IOrder[]>,

  /**
   * Retrieves a specific order by its unique ID.
   * 
   * @param id - The unique ID of the order.
   * @param tenantId - Optional tenant identifier for logical partitioning validation.
   * @returns A promise resolving to the order or null if not found.
   */
  getOrder: (id: string, tenantId?: string) => ordersService.getById(id, tenantId) as Promise<IOrder | null>,

  /**
   * Creates a new order in Firestore.
   * 
   * @param data - The order object data excluding the ID.
   * @param tenantId - Optional tenant identifier.
   * @returns A promise resolving to the created order's ID or write result.
   */
  createOrder: (data: Omit<IOrder, 'id'> & { tenantId?: string }, tenantId?: string) => {
    // Hard validation rule: Zero-item food orders must never be created
    if (!data.items || !Array.isArray(data.items) || data.items.length === 0) {
      throw new Error('Order creation rejected: An order must contain at least one valid menu item.');
    }
    const orderTotal = Number(data.total ?? (data as any).totalAmount ?? 0);
    if (orderTotal <= 0 && data.items.length === 0) {
      throw new Error('Order creation rejected: Order total cannot be zero with no items.');
    }
    return ordersService.create(data, { tenantId: tenantId || data.tenantId });
  },

  /**
   * Updates an existing order's fields in Firestore.
   * 
   * @param id - The unique ID of the order.
   * @param data - Partial order fields to update.
   * @param tenantId - Optional tenant identifier.
   * @returns A promise resolving when the update is complete.
   */
  updateOrder: (id: string, data: Partial<IOrder> & { tenantId?: string }, tenantId?: string) =>
    ordersService.update(id, data, { tenantId: tenantId || data.tenantId }),

  /**
   * Deletes an order from Firestore.
   * 
   * @param id - The unique ID of the order to delete.
   * @param tenantId - Optional tenant identifier.
   * @returns A promise resolving when the deletion is complete.
   */
  deleteOrder: (id: string, tenantId?: string) => ordersService.delete(id, tenantId),

  /**
   * Retrieves active kitchen tickets for the given tenant workspace.
   * 
   * @param tenantId - Optional tenant identifier.
   * @returns A promise resolving to kitchen ticket documents.
   */
  /**
   * Retrieves active kitchen tickets for the given tenant workspace.
   * 
   * @param tenantId - Optional tenant identifier.
   * @returns A promise resolving to kitchen ticket documents.
   */
  getKitchenTickets: (tenantId?: string) => kitchenTicketsService.getAll(tenantId),

  /**
   * Updates fields of a specific kitchen ticket.
   * 
   * @param id - The unique ID of the kitchen ticket.
   * @param data - Custom update parameters.
   * @param tenantId - Optional tenant identifier.
   * @returns A promise resolving when the ticket is updated.
   */
  updateKitchenTicket: (id: string, data: any, tenantId?: string) => kitchenTicketsService.update(id, data, tenantId),

  /**
   * Generates or returns an existing persistent KOT record for an order.
   */
  createKotForOrder: (tenantId: string, order: IOrder, options?: any) =>
    kotService.createKotForOrder(tenantId, order, options),

  /**
   * Retrieves all KOTs for a specific canonical order.
   */
  getTicketsForOrder: (tenantId: string, orderId: string) =>
    kotService.getTicketsForOrder(tenantId, orderId),

  /**
   * Real-time subscription to active KOTs.
   */
  subscribeToKitchenTickets: (tenantId: string, callback: (tickets: any[]) => void) =>
    kotService.subscribeToKitchenTickets(tenantId, callback),

  /**
   * Updates ticket preparation status.
   */
  updateTicketStatus: (tenantId: string, ticketId: string, nextStatus: any, actor?: any) =>
    kotService.updateTicketStatus(tenantId, ticketId, nextStatus, actor),
};
export default orderService;


