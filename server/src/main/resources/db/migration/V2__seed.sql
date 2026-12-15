-- Two drivers (PIN 1234 / 5678, demo only) and a morning round in Manchester.
insert into drivers (id, name, salt, pin_hash) values
  ('drv-amir', 'Amir', 's1', encode(sha256(convert_to('s1' || '1234', 'UTF8')), 'hex')),
  ('drv-bea', 'Bea', 's2', encode(sha256(convert_to('s2' || '5678', 'UTF8')), 'hex'));
insert into jobs (id, driver_id, customer, address, lat, lon, window_start, window_end) values
  ('job-1001', 'drv-amir', 'Northern Quarter Cafe', '12 Oldham St, Manchester M1 1JQ', 53.4826, -2.2353, now(), now() + interval '2 hours'),
  ('job-1002', 'drv-amir', 'Ancoats Bikes', '5 Blossom St, Manchester M4 6AJ', 53.4846, -2.2276, now(), now() + interval '3 hours'),
  ('job-1003', 'drv-amir', 'Castlefield Studio', '3 Liverpool Rd, Manchester M3 4NQ', 53.4766, -2.2546, now(), now() + interval '4 hours'),
  ('job-2001', 'drv-bea', 'Salford Quays Office', '1 The Quays, Salford M50 3AZ', 53.4723, -2.2985, now(), now() + interval '2 hours');
