export interface OrderItem {
  sku: string;
  quantity: number;
  unitPrice: number;
}

export interface Order {
  id: string;
  customerId: string;
  status: 'PENDING' | 'CONFIRMED' | 'CANCELLED' | string;
  currency: string;
  totalAmount: number;
  failureReason: string | null;
  createdAt: string;
  updatedAt: string;
  items: OrderItem[];
}

export interface PageResponse<T> {
  content: T[];
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface Saga {
  sagaId: string;
  orderId: string;
  state: string;
  failureReason: string | null;
  createdAt: string;
  updatedAt: string;
}

export interface Stock {
  sku: string;
  available: number;
  reserved: number;
}

export interface DltMessage {
  id: string;
  originalTopic: string;
  dltTopic: string;
  messageKey: string;
  payload: string;
  exceptionMessage: string;
  receivedAt: string;
  replayedAt: string | null;
}

export interface DltRow extends DltMessage {
  service: string;
  baseUrl: string;
}

export const CATALOG = [
  { sku: 'SKU-WIDGET', label: 'Widget', unitPrice: 19.99 },
  { sku: 'SKU-GADGET', label: 'Gadget', unitPrice: 29.99 },
  { sku: 'SKU-OUT-OF-STOCK', label: 'Out of stock demo', unitPrice: 19.99 },
  { sku: 'SKU-PAYMENT-DECLINE', label: 'Payment decline demo', unitPrice: 19.99 },
] as const;
