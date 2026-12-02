import random
r = random.Random(42)
with open('prices_sorted.csv', 'w') as f:
    f.write('sku,price_cents\n')
    for i in range(1, 500001):
        f.write(f'{i},{r.randint(100, 1000000)}\n')
