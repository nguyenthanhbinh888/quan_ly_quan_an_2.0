ALTER TABLE guest_requests ADD COLUMN tracking_code VARCHAR(30) UNIQUE;
ALTER TABLE guest_requests ADD COLUMN pickup_at DATETIME;
ALTER TABLE guest_requests ADD COLUMN order_id BIGINT UNIQUE;
ALTER TABLE guest_requests ADD COLUMN rejection VARCHAR(255);
ALTER TABLE guest_requests ADD CONSTRAINT fk_guest_order FOREIGN KEY (order_id) REFERENCES orders(id);

CREATE TABLE guest_request_items (
    request_id BIGINT NOT NULL,
    menu_item_id BIGINT NOT NULL,
    item_name VARCHAR(150) NOT NULL,
    quantity INT NOT NULL,
    unit_price DECIMAL(12,2) NOT NULL,
    PRIMARY KEY(request_id, menu_item_id),
    FOREIGN KEY(request_id) REFERENCES guest_requests(id),
    FOREIGN KEY(menu_item_id) REFERENCES menu_items(id)
);
